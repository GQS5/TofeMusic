package com.tofemusic.storage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * File operations shared by the per-player stores (settings, favorites,
 * stats). Every method runs on the calling (I/O) thread.
 */
public final class PlayerFiles {

    /** Thrown by a parser when file content is structurally invalid. */
    public static final class FormatProblem extends Exception {
        public FormatProblem(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** Parses file content, throwing {@link FormatProblem} for invalid content. */
    @FunctionalInterface
    public interface Parser<T> {
        T parse(String content) throws FormatProblem;
    }

    private PlayerFiles() {
    }

    /**
     * Reads and parses a player file, distinguishing a missing file, an
     * unparseable file and an unreadable file.
     */
    public static <T> PlayerDataCache.LoadResult<T> read(Path path, Parser<T> parser) {
        if (!Files.exists(path)) {
            return PlayerDataCache.LoadResult.notFound();
        }
        if (!Files.isRegularFile(path)) {
            return PlayerDataCache.LoadResult.corrupt("not a regular file");
        }
        String content;
        try {
            content = Files.readString(path, StandardCharsets.UTF_8);
        } catch (NoSuchFileException e) {
            return PlayerDataCache.LoadResult.notFound();
        } catch (IOException e) {
            return PlayerDataCache.LoadResult.failed(e.getMessage() == null ? e.toString() : e.getMessage());
        }
        try {
            T value = parser.parse(content);
            return value == null ? PlayerDataCache.LoadResult.corrupt("empty value")
                    : PlayerDataCache.LoadResult.found(value);
        } catch (FormatProblem e) {
            return PlayerDataCache.LoadResult.corrupt(e.getMessage());
        } catch (RuntimeException e) {
            return PlayerDataCache.LoadResult.corrupt(String.valueOf(e));
        }
    }

    /**
     * Writes {@code content} to {@code target} through a temp file. In
     * {@link PlayerDataCache.WriteMode#CREATE_NEW} mode an existing target is
     * never replaced. The temp file is always cleaned up.
     */
    public static PlayerDataCache.WriteOutcome write(Path directory, Path target, String content,
                                                     PlayerDataCache.WriteMode mode, Logger logger,
                                                     String what) {
        Path temp = null;
        try {
            Files.createDirectories(directory);
            if (mode == PlayerDataCache.WriteMode.CREATE_NEW && Files.exists(target)) {
                logger.warning("TofeMusic: not replacing " + what + " file " + target.getFileName()
                        + ": it appeared on disk after startup and was never read; it will be read on next access");
                return PlayerDataCache.WriteOutcome.CONFLICT;
            }
            temp = directory.resolve(target.getFileName() + ".tmp." + System.nanoTime());
            Files.writeString(temp, content, StandardCharsets.UTF_8);
            if (mode == PlayerDataCache.WriteMode.CREATE_NEW) {
                // ATOMIC_MOVE always replaces on Windows; a plain rename does not.
                Files.move(temp, target);
            } else {
                com.tofemusic.core.storage.AtomicFiles.replace(temp, target);
            }
            temp = null;
            return PlayerDataCache.WriteOutcome.WRITTEN;
        } catch (FileAlreadyExistsException e) {
            logger.warning("TofeMusic: not replacing " + what + " file " + target.getFileName()
                    + ": it appeared on disk while being created");
            return PlayerDataCache.WriteOutcome.CONFLICT;
        } catch (IOException | RuntimeException e) {
            logger.log(Level.WARNING, "TofeMusic: failed to save " + what + " file " + target, e);
            return PlayerDataCache.WriteOutcome.FAILED;
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignored) {
                    // Best effort: a leftover temp file is harmless.
                }
            }
        }
    }

    /**
     * Stops accepting writes, waits for the queued ones to land, then stops the
     * executor. Writes submitted afterwards are refused (and reported by the
     * cache) rather than silently dropped.
     */
    public static void shutdown(ExecutorService executor, Logger logger, String what) {
        // A load may still queue its write: drain a few rounds first.
        for (int round = 0; round < 3; round++) {
            flush(executor, logger, what);
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                int dropped = executor.shutdownNow().size();
                logger.severe("TofeMusic: timed out flushing " + what + "; " + dropped
                        + " queued write(s) were not saved");
            }
        } catch (InterruptedException e) {
            int dropped = executor.shutdownNow().size();
            logger.severe("TofeMusic: interrupted while flushing " + what + "; " + dropped
                    + " queued write(s) were not saved");
            Thread.currentThread().interrupt();
        }
    }

    /** Waits for every write queued so far to land. */
    public static void flush(ExecutorService executor, Logger logger, String what) {
        try {
            executor.submit(() -> null).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            logger.log(Level.WARNING, "TofeMusic: timed out flushing " + what, e);
        }
    }

    /** Logs a persistence failure at a level that matches its severity. */
    public static java.util.function.Consumer<PlayerDataCache.PersistenceFailure> logTo(Logger logger,
                                                                                       String what) {
        return failure -> {
            Level level = switch (failure.kind()) {
                case LOAD_CORRUPT, MUTATION_REJECTED, WRITE_REJECTED, WRITE_CONFLICT -> Level.SEVERE;
                case LOAD_FAILED, WRITE_FAILED -> Level.WARNING;
            };
            String hint = failure.kind() == PlayerDataCache.PersistenceFailure.Kind.LOAD_CORRUPT
                    ? " The file is kept unchanged and will not be overwritten; fix or remove it."
                    : "";
            logger.log(level, "TofeMusic: " + what + " for " + failure.playerId() + ": "
                    + failure.kind() + " (" + failure.detail() + ")." + hint);
        };
    }
}
