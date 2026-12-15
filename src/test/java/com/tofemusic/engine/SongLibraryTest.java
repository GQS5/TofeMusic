package com.tofemusic.engine;

import com.tofemusic.api.SongLoadResult;
import com.tofemusic.model.Song;
import com.tofemusic.parser.ParserException;
import com.tofemusic.parser.SongParser;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SongLibraryTest {

    private static final Logger LOG = Logger.getLogger("test");

    @Test
    void loadAsyncParsesOffThreadWithSingleFlight() throws Exception {
        Path dir = Files.createTempDirectory("tofemusic-lib");
        Files.write(dir.resolve("x.fake"), new byte[]{1, 2, 3});

        AtomicReference<String> parserThread = new AtomicReference<>();
        AtomicInteger parses = new AtomicInteger();
        SongParser fake = fakeParser(parserThread, parses, 200);

        SongCache cache = new SongCache(8);
        SongLibrary library = new SongLibrary(dir, cache, List.of(fake), LOG);
        try {
            String callerThread = Thread.currentThread().getName();
            CompletableFuture<SongLoadResult> first = library.loadAsync("x");
            CompletableFuture<SongLoadResult> second = library.loadAsync("x");

            assertSame(first, second, "concurrent requests for the same song share one load");

            SongLoadResult result = first.get(5, TimeUnit.SECONDS);
            assertInstanceOf(SongLoadResult.Loaded.class, result);
            assertEquals(1, parses.get(), "exactly one parse for two concurrent requests");

            assertNotEquals(callerThread, parserThread.get(), "parse happened off the calling thread");
            assertTrue(library.getCached("x").isPresent(), "loaded song is cached");
            assertEquals(1, library.cachedSongCount());
        } finally {
            library.shutdown();
        }
    }

    @Test
    void loadAsyncDistinguishesNotFoundFromParseFailure() throws Exception {
        Path dir = Files.createTempDirectory("tofemusic-lib2");
        Files.write(dir.resolve("ok.fake"), new byte[]{1});

        SongLibrary library = new SongLibrary(dir, new SongCache(8),
                List.of(new ThrowingParser("boom")), LOG);
        try {
            SongLoadResult notFound = library.loadAsync("missing").get(5, TimeUnit.SECONDS);
            assertInstanceOf(SongLoadResult.NotFound.class, notFound);

            SongLoadResult failed = library.loadAsync("ok").get(5, TimeUnit.SECONDS);
            assertInstanceOf(SongLoadResult.ParseFailed.class, failed, "parse failure surfaces explicitly");
            assertEquals("boom", ((SongLoadResult.ParseFailed) failed).message());
        } finally {
            library.shutdown();
        }
    }

    @Test
    void loadSynchronousBlockingVariantStillWorks() throws Exception {
        Path dir = Files.createTempDirectory("tofemusic-lib3");
        Files.write(dir.resolve("x.fake"), new byte[]{1});

        AtomicReference<String> parserThread = new AtomicReference<>();
        AtomicInteger parses = new AtomicInteger();
        SongLibrary library = new SongLibrary(dir, new SongCache(8),
                List.of(fakeParser(parserThread, parses, 0)), LOG);
        try {
            assertTrue(library.load("x").isPresent());
            assertEquals(Thread.currentThread().getName(), parserThread.get(),
                    "sync load runs on the calling thread by design");
        } finally {
            library.shutdown();
        }
    }

    @Test
    void rescanClearsCacheSoEditedSongsAreReRead() throws Exception {
        Path dir = Files.createTempDirectory("tofemusic-rescan-cache");
        Files.write(dir.resolve("x.fake"), new byte[]{1});

        SongLibrary library = new SongLibrary(dir, new SongCache(8),
                List.of(fakeParser(new AtomicReference<>(), new AtomicInteger(), 0)), LOG);
        try {
            assertTrue(library.load("x").isPresent());
            assertTrue(library.getCached("x").isPresent());

            library.rescan();

            assertTrue(library.getCached("x").isEmpty(), "rescan drops parsed songs so edited files are re-read");
        } finally {
            library.shutdown();
        }
    }

    @Test
    void rescanReflectsSongsRemovedFromDisk() throws Exception {
        Path dir = Files.createTempDirectory("tofemusic-rescan-removed");
        Files.write(dir.resolve("x.fake"), new byte[]{1});

        SongLibrary library = new SongLibrary(dir, new SongCache(8),
                List.of(fakeParser(new AtomicReference<>(), new AtomicInteger(), 0)), LOG);
        try {
            assertTrue(library.load("x").isPresent());

            Files.delete(dir.resolve("x.fake"));
            library.rescan();

            assertTrue(library.listSongs().isEmpty());
            assertInstanceOf(SongLoadResult.NotFound.class,
                    library.loadAsync("x").get(5, TimeUnit.SECONDS),
                    "a song removed from disk no longer resolves after a reload");
        } finally {
            library.shutdown();
        }
    }

    @Test
    void songNamesResolveAcrossCaseWhitespaceAndExtension() throws Exception {
        Path dir = Files.createTempDirectory("tofemusic-normalize");
        Files.write(dir.resolve("Bad Apple.fake"), new byte[]{1});

        SongLibrary library = new SongLibrary(dir, new SongCache(8),
                List.of(new SongParser() {
                    @Override
                    public String format() {
                        return "fake";
                    }

                    @Override
                    public Set<String> extensions() {
                        return Set.of("fake");
                    }

                    @Override
                    public Song parse(String songId, InputStream input) {
                        return TestSongs.syntheticSong(songId, 10, 10.0);
                    }
                }), LOG);
        try {
            for (String variant : new String[]{
                    "bad apple", "BAD APPLE", "Bad Apple", "bad apple.nbs", "  bad apple  "}) {
                SongLoadResult result = library.loadAsync(variant).get(5, TimeUnit.SECONDS);
                assertInstanceOf(SongLoadResult.Loaded.class, result,
                        "variant must resolve: '" + variant + "'");
                assertEquals("bad apple", ((SongLoadResult.Loaded) result).song().id());
            }
            assertInstanceOf(SongLoadResult.NotFound.class,
                    library.loadAsync("missing").get(5, TimeUnit.SECONDS));
        } finally {
            library.shutdown();
        }
    }

    @Test
    void dotsInsideSongNamesAreNotTreatedAsExtensions() throws Exception {
        Path dir = Files.createTempDirectory("tofemusic-normalize-dots");
        Files.write(dir.resolve("Mr. Sandman.fake"), new byte[]{1});

        SongLibrary library = new SongLibrary(dir, new SongCache(8),
                List.of(fakeParser(new AtomicReference<>(), new AtomicInteger(), 0)), LOG);
        try {
            assertTrue(library.contains("Mr. Sandman"));
            assertFalse(library.contains("Mr"), "the dot is part of the name, not an extension");
            assertEquals(Set.of("mr. sandman"), Set.copyOf(library.listSongs()));
        } finally {
            library.shutdown();
        }
    }

    private static SongParser fakeParser(AtomicReference<String> thread, AtomicInteger parses, long sleepMs) {
        return new SongParser() {
            @Override
            public String format() {
                return "fake";
            }

            @Override
            public Set<String> extensions() {
                return Set.of("fake");
            }

            @Override
            public Song parse(String songId, InputStream input) throws ParserException {
                thread.set(Thread.currentThread().getName());
                parses.incrementAndGet();
                if (sleepMs > 0) {
                    try {
                        Thread.sleep(sleepMs);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                return TestSongs.syntheticSong(songId, 10, 10.0);
            }
        };
    }

    private static final class ThrowingParser implements SongParser {

        private final String message;

        ThrowingParser(String message) {
            this.message = message;
        }

        @Override
        public String format() {
            return "fake";
        }

        @Override
        public Set<String> extensions() {
            return Set.of("fake");
        }

        @Override
        public Song parse(String songId, InputStream input) throws ParserException {
            throw new ParserException(message);
        }
    }
}
