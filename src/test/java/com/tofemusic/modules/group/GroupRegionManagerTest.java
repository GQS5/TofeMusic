package com.tofemusic.modules.group;

import com.tofemusic.core.storage.StorageDomain;
import com.tofemusic.core.storage.StorageManager;
import com.tofemusic.core.storage.YamlStore;
import com.tofemusic.model.RepeatMode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroupRegionManagerTest {

    private static final Logger LOGGER = Logger.getLogger("group-region-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    @TempDir
    Path temp;

    private StorageManager storage;
    private YamlStore store;
    private GroupRegionManager manager;
    private final UUID world = UUID.randomUUID();

    @BeforeEach
    void setUp() throws IOException {
        storage = new StorageManager(temp.resolve("data"), LOGGER);
        storage.start();
        store = storage.store(StorageDomain.REGIONS);
        store.loadAsync().join();
        manager = new GroupRegionManager(3, 100_000, LOGGER);
        manager.attach(store);
        manager.applyLoaded(store.data());
    }

    @AfterEach
    void tearDown() {
        storage.close();
    }

    private GroupRegion region(String name, int fromX, int toX) {
        return new GroupRegion(name, world, RegionBounds.between(fromX, 0, 0, toX, 9, 9),
                GroupPlaybackMode.SYNC, "calm", RepeatMode.ALL, 123L);
    }

    @Test
    void createPersistsEveryFieldAndReloads() {
        GroupResult result = manager.create(region("arena", 0, 9)).join();
        assertInstanceOf(GroupResult.RegionSaved.class, result);

        GroupRegion reloaded = reload();
        assertEquals(region("arena", 0, 9), reloaded);
    }

    private GroupRegion reload() {
        return reload("arena");
    }

    private GroupRegion reload(String name) {
        YamlStore fresh = storage.store(StorageDomain.REGIONS);
        fresh.loadAsync().join();
        GroupRegionManager second = new GroupRegionManager(3, 100_000, LOGGER);
        second.attach(fresh);
        second.applyLoaded(fresh.data());
        return second.find(name).orElseThrow();
    }

    @Test
    void duplicateNamesAreRejected() {
        manager.create(region("arena", 0, 9)).join();
        GroupResult duplicate = manager.create(region("arena", 20, 29)).join();

        assertEquals(GroupResult.Reason.REGION_EXISTS,
                ((GroupResult.Rejected) duplicate).reason());
        assertEquals(1, manager.size());
    }

    @Test
    void overlappingRegionsAreRejectedWithTheConflictingName() {
        manager.create(region("arena", 0, 9)).join();
        GroupResult overlap = manager.create(region("second", 5, 20)).join();

        GroupResult.Rejected rejected = assertInstanceOf(GroupResult.Rejected.class, overlap);
        assertEquals(GroupResult.Reason.OVERLAP, rejected.reason());
        assertEquals("arena", rejected.detail(), "the conflict names the existing region");
        assertEquals(1, manager.size());
    }

    @Test
    void adjacentRegionsAreAccepted() {
        assertInstanceOf(GroupResult.RegionSaved.class, manager.create(region("arena", 0, 9)).join());
        assertInstanceOf(GroupResult.RegionSaved.class, manager.create(region("next", 10, 19)).join());
        assertEquals(2, manager.size());
    }

    @Test
    void aSharedBoundaryBlockIsAnOverlap() {
        manager.create(region("arena", 0, 9)).join();
        GroupResult shared = manager.create(region("edge", 9, 19)).join();
        assertEquals(GroupResult.Reason.OVERLAP, ((GroupResult.Rejected) shared).reason());
    }

    @Test
    void differentWorldsNeverOverlap() {
        manager.create(region("arena", 0, 9)).join();
        GroupRegion otherWorld = new GroupRegion("elsewhere", UUID.randomUUID(),
                RegionBounds.between(0, 0, 0, 9, 9, 9), GroupPlaybackMode.SYNC, null, null, 0);
        assertInstanceOf(GroupResult.RegionSaved.class, manager.create(otherWorld).join());
    }

    @Test
    void oversizedRegionsAreRejected() {
        GroupRegionManager small = new GroupRegionManager(3, 100, LOGGER);
        GroupResult result = small.create(region("huge", 0, 100)).join();
        assertEquals(GroupResult.Reason.INVALID_BOUNDS, ((GroupResult.Rejected) result).reason());
    }

    @Test
    void theRegionLimitIsEnforced() {
        manager.create(region("a", 0, 9)).join();
        manager.create(region("b", 10, 19)).join();
        manager.create(region("c", 20, 29)).join();

        GroupResult fourth = manager.create(region("d", 30, 39)).join();
        assertEquals(GroupResult.Reason.LIMIT_REACHED, ((GroupResult.Rejected) fourth).reason());
    }

    @Test
    void updatesCannotCreateAnOverlap() {
        manager.create(region("arena", 0, 9)).join();
        manager.create(region("second", 20, 29)).join();

        GroupRegion moved = region("second", 5, 25);
        GroupResult result = manager.update(moved).join();

        assertEquals(GroupResult.Reason.OVERLAP, ((GroupResult.Rejected) result).reason());
        assertEquals(20, manager.find("second").orElseThrow().bounds().minX(),
                "the stored region is unchanged after the refusal");
    }

    @Test
    void anUpdateMayKeepItsOwnArea() {
        manager.create(region("arena", 0, 9)).join();
        GroupRegion renamed = manager.find("arena").orElseThrow()
                .withRepeat(RepeatMode.ONE).withPlaylist("other");

        assertInstanceOf(GroupResult.RegionSaved.class, manager.update(renamed).join());
        assertEquals(RepeatMode.ONE, manager.find("arena").orElseThrow().repeat());
        assertEquals("other", manager.find("arena").orElseThrow().playlist());
    }

    @Test
    void deleteRemovesFromMemoryAndDisk() {
        manager.create(region("arena", 0, 9)).join();
        assertInstanceOf(GroupResult.RegionDeleted.class, manager.delete("arena").join());

        assertTrue(manager.find("arena").isEmpty());
        YamlStore fresh = storage.store(StorageDomain.REGIONS);
        fresh.loadAsync().join();
        assertFalse(fresh.data().contains("regions.arena"), "the region is gone from the file");
    }

    @Test
    void deletingAnUnknownRegionIsReported() {
        GroupResult result = manager.delete("ghost").join();
        assertEquals(GroupResult.Reason.REGION_NOT_FOUND, ((GroupResult.Rejected) result).reason());
    }

    @Test
    void invalidStoredRegionsAreKeptInTheFileAndReported() throws IOException {
        Path file = store.file();
        Files.createDirectories(file.getParent());
        Files.writeString(file, String.join("\n",
                "regions:",
                "  good:",
                "    world: " + world,
                "    min: [0, 0, 0]",
                "    max: [9, 9, 9]",
                "    mode: SYNC",
                "    playlist: calm",
                "    repeat: ALL",
                "  broken:",
                "    world: not-a-uuid",
                "    min: [0, 0, 0]",
                "    max: [1, 1, 1]",
                "  overlapping:",
                "    world: " + world,
                "    min: [5, 5, 5]",
                "    max: [50, 50, 50]",
                ""));

        YamlStore fresh = storage.store(StorageDomain.REGIONS);
        fresh.loadAsync().join();
        GroupRegionManager second = new GroupRegionManager(10, 100_000, LOGGER);
        second.attach(fresh);
        GroupRegionManager.LoadOutcome outcome = second.applyLoaded(fresh.data());

        assertEquals(1, outcome.loaded());
        assertEquals(2, outcome.rejected().size());
        assertTrue(outcome.rejected().containsAll(java.util.List.of("broken", "overlapping")));
        assertTrue(Files.readString(file).contains("broken"),
                "an invalid region is never silently deleted from the file");
    }

    @Test
    void aNonMapRegionSectionBlocksSaving() throws IOException {
        Path file = store.file();
        Files.createDirectories(file.getParent());
        Files.writeString(file, "regions: \"this is not a map\"\n");

        YamlStore fresh = storage.store(StorageDomain.REGIONS);
        fresh.loadAsync().join();
        GroupRegionManager second = new GroupRegionManager(10, 100_000, LOGGER);
        second.attach(fresh);
        second.applyLoaded(fresh.data());

        assertFalse(second.isWritable());
        GroupResult result = second.create(region("arena", 0, 9)).join();
        assertEquals(GroupResult.Reason.STORAGE_FAILURE, ((GroupResult.Rejected) result).reason());
        assertEquals("regions: \"this is not a map\"\n", Files.readString(file),
                "the unreadable data is left untouched");
    }

    @Test
    void aSilentRegionRoundTrips() {
        GroupRegion silent = region("vault", 0, 9).withSilent(true);
        assertInstanceOf(GroupResult.RegionSaved.class, manager.create(silent).join());

        GroupRegion reloaded = reload("vault");

        assertTrue(reloaded.silent());
        assertEquals(silent, reloaded);
    }

    @Test
    void regionLookupUsesContainment() {
        manager.create(region("arena", 0, 9)).join();
        assertTrue(manager.regionAt(world, 5, 5, 5).isPresent());
        assertTrue(manager.regionAt(world, 15, 5, 5).isEmpty());
        assertTrue(manager.regionAt(UUID.randomUUID(), 5, 5, 5).isEmpty());
    }

    @Test
    void aCorruptFileIsNeverOverwritten() throws IOException {
        Path file = store.file();
        Files.createDirectories(file.getParent());
        Files.writeString(file, "regions: [unclosed\n");

        YamlStore fresh = storage.store(StorageDomain.REGIONS);
        assertTrue(fresh.loadAsync().join().isFailure());

        assertFalse(fresh.updateAsync(data -> data.set("regions.x", "y")).join().saved());
        assertEquals("regions: [unclosed\n", Files.readString(file));
    }

    @Test
    void namesAreNormalizedToLowerCase() {
        GroupRegion upper = new GroupRegion("Arena", world, RegionBounds.between(0, 0, 0, 1, 1, 1),
                GroupPlaybackMode.ON_ENTRY, null, null, 0);
        assertEquals("arena", upper.name());
        assertNotNull(manager.find("ARENA"));
    }
}
