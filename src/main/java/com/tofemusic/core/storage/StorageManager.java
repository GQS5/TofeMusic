package com.tofemusic.core.storage;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Central owner of module storage. Every file lives under one root, is loaded
 * and saved on one daemon I/O thread, and is handed out as a {@link YamlStore}
 * so modules never create their own paths, threads or writers.
 *
 * <p>Data safety: a read failure keeps the file and the last good data (see
 * {@link YamlStore}), and writes are atomic. During normal play the server
 * thread does not wait on disk I/O. It does wait at enable, for the initial
 * loads, and at disable, for {@link #close()} (bounded at 5 seconds) and the
 * player-data flushes (bounded at 10 seconds each).</p>
 */
public final class StorageManager implements AutoCloseable {

    private final Path root;
    private final Logger logger;
    private final ExecutorService io;
    private final Map<StorageDomain, YamlStore> stores = new EnumMap<>(StorageDomain.class);
    private boolean started;
    private boolean closed;

    public StorageManager(Path root, Logger logger) {
        this.root = root.toAbsolutePath().normalize();
        this.logger = logger;
        this.io = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "TofeMusic-StorageIO");
            thread.setDaemon(true);
            return thread;
        });
    }

    /** Creates the storage root. Safe to call twice. */
    public synchronized void start() throws java.io.IOException {
        if (closed) {
            throw new IllegalStateException("Storage manager is closed");
        }
        if (!started) {
            Files.createDirectories(root);
            started = true;
        }
    }

    public Path root() {
        return root;
    }

    /** The shared store for a domain, created on first use. */
    public synchronized YamlStore store(StorageDomain domain) {
        if (closed) {
            throw new IllegalStateException("Storage manager is closed");
        }
        if (!started) {
            throw new IllegalStateException("Storage manager is not started");
        }
        return stores.computeIfAbsent(domain, key ->
                new YamlStore(key, root.resolve(key.fileName()), io, logger));
    }

    /** Loads every domain on the I/O thread; each result is reported separately. */
    public CompletableFuture<Map<StorageDomain, YamlStore.LoadResult>> loadAll() {
        Map<StorageDomain, CompletableFuture<YamlStore.LoadResult>> pending = new EnumMap<>(StorageDomain.class);
        for (StorageDomain domain : StorageDomain.values()) {
            pending.put(domain, store(domain).loadAsync());
        }
        return CompletableFuture.allOf(pending.values().toArray(new CompletableFuture[0]))
                .thenApply(ignored -> {
                    Map<StorageDomain, YamlStore.LoadResult> results = new EnumMap<>(StorageDomain.class);
                    pending.forEach((domain, future) -> results.put(domain, future.join()));
                    return results;
                });
    }

    /** Saves every domain on the I/O thread; each result is reported separately. */
    public CompletableFuture<Map<StorageDomain, YamlStore.SaveResult>> saveAll() {
        Map<StorageDomain, CompletableFuture<YamlStore.SaveResult>> pending = new EnumMap<>(StorageDomain.class);
        synchronized (this) {
            for (StorageDomain domain : stores.keySet()) {
                pending.put(domain, stores.get(domain).saveAsync());
            }
        }
        return CompletableFuture.allOf(pending.values().toArray(new CompletableFuture[0]))
                .thenApply(ignored -> {
                    Map<StorageDomain, YamlStore.SaveResult> results = new EnumMap<>(StorageDomain.class);
                    pending.forEach((domain, future) -> results.put(domain, future.join()));
                    return results;
                });
    }

    /** Flushes queued work, then stops the I/O thread. Idempotent. */
    @Override
    public void close() {
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
        }
        io.shutdown();
        try {
            if (!io.awaitTermination(5, TimeUnit.SECONDS)) {
                io.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            io.shutdownNow();
        }
    }

    public synchronized boolean isClosed() {
        return closed;
    }
}
