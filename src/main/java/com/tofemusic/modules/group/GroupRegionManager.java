package com.tofemusic.modules.group;

import com.tofemusic.core.storage.YamlStore;
import com.tofemusic.model.RepeatMode;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The single owner of region definitions: validation (names, bounds, volume,
 * count, overlap), the spatial chunk index used by movement detection, and
 * persistence through the shared {@code REGIONS} storage domain.
 *
 * <p>Mutations update memory under the manager lock and persist through
 * {@link YamlStore#updateAsync}; a failed write rolls the memory change back so
 * memory and disk never disagree. Stored entries that fail validation are
 * reported and left untouched in the file - never silently deleted.</p>
 */
public final class GroupRegionManager {

    public static final String REGIONS_PATH = "regions";

    private final int maxRegions;
    private final long maxVolume;
    private final Logger logger;

    private final Map<String, GroupRegion> regions = new LinkedHashMap<>();
    private final Map<String, String> rejected = new LinkedHashMap<>();
    private final Map<ChunkKey, List<String>> chunkIndex = new HashMap<>();
    private final List<String> oversized = new ArrayList<>();

    private YamlStore store;
    private boolean writable = true;
    private boolean loaded;

    public GroupRegionManager(int maxRegions, long maxVolume, Logger logger) {
        this.maxRegions = Math.max(1, maxRegions);
        this.maxVolume = Math.max(1, maxVolume);
        this.logger = logger;
    }

    // ------------------------------------------------------------------
    // Loading
    // ------------------------------------------------------------------

    public synchronized void attach(YamlStore store) {
        this.store = store;
    }

    public synchronized boolean isLoaded() {
        return loaded;
    }

    /** False when the stored region section is not a map; saving is refused then. */
    public synchronized boolean isWritable() {
        return writable;
    }

    public synchronized List<String> rejectedEntries() {
        return List.copyOf(rejected.keySet());
    }

    /** Load outcome: how many regions are usable and which stored entries were refused. */
    public record LoadOutcome(int loaded, List<String> rejected) {
        public boolean hasRejected() {
            return !rejected.isEmpty();
        }
    }

    /**
     * Applies an already-read configuration (call on the main thread after the
     * async read). Invalid, overlapping or oversized entries are skipped and
     * reported; the file keeps them.
     */
    public synchronized LoadOutcome applyLoaded(YamlConfiguration data) {
        regions.clear();
        rejected.clear();
        chunkIndex.clear();
        oversized.clear();
        writable = true;

        if (data != null && data.isConfigurationSection(REGIONS_PATH)) {
            ConfigurationSection section = data.getConfigurationSection(REGIONS_PATH);
            for (String key : section.getKeys(false)) {
                if (!section.isConfigurationSection(key)) {
                    rejected.put(key, "not a region map");
                    continue;
                }
                GroupRegion region;
                try {
                    region = parse(key, section.getConfigurationSection(key));
                } catch (RuntimeException e) {
                    rejected.put(key, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                    continue;
                }
                String problem = validateStored(region);
                if (problem != null) {
                    rejected.put(key, problem);
                    continue;
                }
                regions.put(region.name(), region);
            }
        } else if (data != null && data.contains(REGIONS_PATH)) {
            writable = false;
            logger.severe("TofeMusic: " + REGIONS_PATH + " is not a map - region data is left "
                    + "untouched and saving is disabled until the file is fixed");
        }

        for (Map.Entry<String, String> entry : rejected.entrySet()) {
            logger.warning("TofeMusic: stored region '" + entry.getKey() + "' was not loaded: "
                    + entry.getValue() + " (kept in the file)");
        }
        rebuildIndex();
        loaded = true;
        return new LoadOutcome(regions.size(), List.copyOf(rejected.keySet()));
    }

    private String validateStored(GroupRegion region) {
        if (regions.containsKey(region.name())) {
            return "duplicate region name";
        }
        if (region.bounds().volume() > maxVolume) {
            return "too large (" + region.bounds().volume() + " blocks, max " + maxVolume + ")";
        }
        for (GroupRegion existing : regions.values()) {
            if (existing.overlaps(region)) {
                return "overlaps region '" + existing.name() + "'";
            }
        }
        if (regions.size() >= maxRegions) {
            return "region limit reached (" + maxRegions + ")";
        }
        return null;
    }

    static GroupRegion parse(String name, ConfigurationSection section) {
        String world = section.getString("world");
        List<Integer> min = section.getIntegerList("min");
        List<Integer> max = section.getIntegerList("max");
        if (world == null || min.size() != 3 || max.size() != 3) {
            throw new IllegalArgumentException("missing world or corners");
        }
        return new GroupRegion(name, UUID.fromString(world),
                RegionBounds.between(min.get(0), min.get(1), min.get(2),
                        max.get(0), max.get(1), max.get(2)),
                GroupPlaybackMode.parse(section.getString("mode")),
                section.getString("playlist"),
                parseRepeat(section.getString("repeat")),
                section.getBoolean("silent", false),
                section.getLong("created-at", 0L));
    }

    static RepeatMode parseRepeat(String value) {
        if (value == null) {
            return RepeatMode.NONE;
        }
        try {
            return RepeatMode.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return RepeatMode.NONE;
        }
    }

    // ------------------------------------------------------------------
    // Queries
    // ------------------------------------------------------------------

    public synchronized List<GroupRegion> regions() {
        return List.copyOf(regions.values());
    }

    public synchronized Optional<GroupRegion> find(String name) {
        return name == null ? Optional.empty()
                : Optional.ofNullable(regions.get(name.trim().toLowerCase(Locale.ROOT)));
    }

    public synchronized int size() {
        return regions.size();
    }

    /** The region containing a block, found through the chunk index. */
    public synchronized Optional<GroupRegion> regionAt(UUID worldId, int x, int y, int z) {
        if (worldId == null) {
            return Optional.empty();
        }
        List<String> names = chunkIndex.get(new ChunkKey(worldId, x >> 4, z >> 4));
        if (names != null) {
            for (String name : names) {
                GroupRegion region = regions.get(name);
                if (region != null && region.contains(worldId, x, y, z)) {
                    return Optional.of(region);
                }
            }
        }
        for (String name : oversized) {
            GroupRegion region = regions.get(name);
            if (region != null && region.contains(worldId, x, y, z)) {
                return Optional.of(region);
            }
        }
        return Optional.empty();
    }

    // ------------------------------------------------------------------
    // Mutations (persisted)
    // ------------------------------------------------------------------

    public CompletableFuture<GroupResult> create(GroupRegion region) {
        GroupResult refusal;
        synchronized (this) {
            refusal = checkWritable();
            if (refusal == null) {
                refusal = validateNew(region);
            }
            if (refusal != null) {
                return CompletableFuture.completedFuture(refusal);
            }
            regions.put(region.name(), region);
            rebuildIndex();
        }
        return persistRegion(region, () -> removeInMemory(region));
    }

    public CompletableFuture<GroupResult> update(GroupRegion region) {
        GroupRegion previous;
        GroupResult refusal;
        synchronized (this) {
            refusal = checkWritable();
            if (refusal == null) {
                previous = regions.get(region.name());
                if (previous == null) {
                    refusal = new GroupResult.Rejected(GroupResult.Reason.REGION_NOT_FOUND, region.name());
                }
                if (refusal == null) {
                    refusal = validateUpdate(region);
                }
                if (refusal == null) {
                    regions.put(region.name(), region);
                    rebuildIndex();
                    return persistRegion(region, () -> replaceIfCurrent(region, previous));
                }
            }
        }
        return CompletableFuture.completedFuture(refusal);
    }

    public CompletableFuture<GroupResult> delete(String name) {
        GroupRegion removed;
        synchronized (this) {
            GroupResult refusal = checkWritable();
            if (refusal != null) {
                return CompletableFuture.completedFuture(refusal);
            }
            removed = name == null ? null : regions.remove(name.trim().toLowerCase(Locale.ROOT));
            if (removed == null) {
                return CompletableFuture.completedFuture(new GroupResult.Rejected(
                        GroupResult.Reason.REGION_NOT_FOUND, name));
            }
            rebuildIndex();
        }
        YamlStore target = store;
        if (target == null) {
            return CompletableFuture.completedFuture(new GroupResult.RegionDeleted(removed.name()));
        }
        return target.updateAsync(data -> data.set(REGIONS_PATH + "." + removed.name(), null))
                .thenApply(save -> {
                    if (save.saved()) {
                        return new GroupResult.RegionDeleted(removed.name());
                    }
                    reinsertAfterFailedDelete(removed);
                    return new GroupResult.Rejected(GroupResult.Reason.STORAGE_FAILURE, removed.name());
                });
    }

    private GroupResult checkWritable() {
        if (store != null && !loaded) {
            // The stored regions are not in memory yet: a change now would be
            // computed against empty data.
            return new GroupResult.Rejected(GroupResult.Reason.NOT_READY,
                    "region storage is still loading");
        }
        if (!writable) {
            return new GroupResult.Rejected(GroupResult.Reason.STORAGE_FAILURE,
                    "region storage is not writable");
        }
        return null;
    }

    private GroupResult validateNew(GroupRegion region) {
        if (region == null) {
            return new GroupResult.Rejected(GroupResult.Reason.INVALID_ARGUMENT, "region");
        }
        if (regions.containsKey(region.name())) {
            return new GroupResult.Rejected(GroupResult.Reason.REGION_EXISTS, region.name());
        }
        if (regions.size() >= maxRegions) {
            return new GroupResult.Rejected(GroupResult.Reason.LIMIT_REACHED, String.valueOf(maxRegions));
        }
        return validateGeometry(region, null);
    }

    private GroupResult validateUpdate(GroupRegion region) {
        if (region == null) {
            return new GroupResult.Rejected(GroupResult.Reason.INVALID_ARGUMENT, "region");
        }
        return validateGeometry(region, region.name());
    }

    private GroupResult validateGeometry(GroupRegion region, String ignoreName) {
        if (region.bounds().volume() > maxVolume) {
            return new GroupResult.Rejected(GroupResult.Reason.INVALID_BOUNDS,
                    region.bounds().volume() + " blocks (max " + maxVolume + ")");
        }
        for (GroupRegion existing : regions.values()) {
            if (existing.name().equals(ignoreName)) {
                continue;
            }
            if (existing.overlaps(region)) {
                return new GroupResult.Rejected(GroupResult.Reason.OVERLAP, existing.name());
            }
        }
        return null;
    }

    private CompletableFuture<GroupResult> persistRegion(GroupRegion region, Runnable rollback) {
        YamlStore target = store;
        if (target == null) {
            return CompletableFuture.completedFuture(new GroupResult.RegionSaved(region));
        }
        return target.updateAsync(data -> writeRegion(data, region)).thenApply(save -> {
            if (save.saved()) {
                return new GroupResult.RegionSaved(region);
            }
            rollback.run();
            logger.log(Level.WARNING, "TofeMusic: could not persist region " + region.name(),
                    save.cause());
            return new GroupResult.Rejected(GroupResult.Reason.STORAGE_FAILURE, region.name());
        });
    }

    /** Undoes a failed create, only while that exact region is still in place. */
    private synchronized void removeInMemory(GroupRegion created) {
        if (regions.get(created.name()) == created) {
            regions.remove(created.name());
            rebuildIndex();
        }
    }

    /** Undoes a failed update, only while the failed version is still in place. */
    private synchronized void replaceIfCurrent(GroupRegion failed, GroupRegion previous) {
        if (previous != null && regions.get(failed.name()) == failed) {
            regions.put(failed.name(), previous);
            rebuildIndex();
        }
    }

    /**
     * Undoes a failed delete: the region is still on disk, so it is put back,
     * unless its name was reused or its space was claimed in the meantime.
     */
    private synchronized void reinsertAfterFailedDelete(GroupRegion removed) {
        if (regions.containsKey(removed.name())) {
            return;
        }
        for (GroupRegion existing : regions.values()) {
            if (existing.overlaps(removed)) {
                logger.severe("TofeMusic: region " + removed.name() + " could not be deleted from storage and "
                        + "now overlaps " + existing.name() + "; it stays removed in memory - check regions.yml");
                return;
            }
        }
        regions.put(removed.name(), removed);
        rebuildIndex();
    }

    static void writeRegion(YamlConfiguration data, GroupRegion region) {
        String path = REGIONS_PATH + "." + region.name();
        data.set(path + ".world", region.worldId().toString());
        data.set(path + ".min", List.of(region.bounds().minX(), region.bounds().minY(),
                region.bounds().minZ()));
        data.set(path + ".max", List.of(region.bounds().maxX(), region.bounds().maxY(),
                region.bounds().maxZ()));
        data.set(path + ".mode", region.mode().name());
        data.set(path + ".playlist", region.playlist());
        data.set(path + ".repeat", region.repeat().name());
        data.set(path + ".silent", region.silent());
        data.set(path + ".created-at", region.createdAt());
    }

    // ------------------------------------------------------------------
    // Chunk index
    // ------------------------------------------------------------------

    /** Above this many chunks a region is checked linearly instead of indexed. */
    static final long MAX_INDEXED_CHUNKS = 8192;

    private void rebuildIndex() {
        chunkIndex.clear();
        oversized.clear();
        for (GroupRegion region : regions.values()) {
            if (region.bounds().horizontalChunks() > MAX_INDEXED_CHUNKS) {
                oversized.add(region.name());
                continue;
            }
            for (int chunkX = region.bounds().minX() >> 4;
                 chunkX <= region.bounds().maxX() >> 4; chunkX++) {
                for (int chunkZ = region.bounds().minZ() >> 4;
                     chunkZ <= region.bounds().maxZ() >> 4; chunkZ++) {
                    chunkIndex.computeIfAbsent(new ChunkKey(region.worldId(), chunkX, chunkZ),
                            ignored -> new ArrayList<>(2)).add(region.name());
                }
            }
        }
    }

    private record ChunkKey(UUID world, int x, int z) {
    }
}
