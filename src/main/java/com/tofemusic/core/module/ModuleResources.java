package com.tofemusic.core.module;

import com.tofemusic.platform.PlatformScheduler;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Everything one activation of a module allocated: tasks, listeners, files,
 * sessions, anything {@link AutoCloseable}. The manager closes this registry on
 * disable or failure, in reverse registration order, and each failure is logged
 * without hiding the others. Closing is idempotent.
 */
public final class ModuleResources implements AutoCloseable {

    private final ModuleId owner;
    private final Logger logger;
    private final List<AutoCloseable> resources = new ArrayList<>();
    private boolean closed;

    public ModuleResources(ModuleId owner, Logger logger) {
        this.owner = owner;
        this.logger = logger;
    }

    /** Registers a resource for cleanup and returns it unchanged. */
    public <T extends AutoCloseable> T track(T resource) {
        if (resource == null) {
            return null;
        }
        boolean alreadyClosed;
        synchronized (this) {
            alreadyClosed = closed;
            if (!alreadyClosed) {
                resources.add(resource);
            }
        }
        if (alreadyClosed) {
            closeNow(resource);
            throw new IllegalStateException("Module " + owner + " is already closed; resource was released");
        }
        return resource;
    }

    /** Registers a plain cleanup callback. */
    public void onClose(Runnable cleanup) {
        if (cleanup != null) {
            track(cleanup::run);
        }
    }

    /** Cancels a scheduled task when the module goes away. */
    public void trackTask(PlatformScheduler.Task task) {
        if (task != null) {
            track(task::cancel);
        }
    }

    public synchronized boolean isClosed() {
        return closed;
    }

    public synchronized int size() {
        return resources.size();
    }

    @Override
    public void close() {
        List<AutoCloseable> toClose;
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
            toClose = new ArrayList<>(resources);
            resources.clear();
        }
        for (int i = toClose.size() - 1; i >= 0; i--) {
            closeNow(toClose.get(i));
        }
    }

    private void closeNow(AutoCloseable resource) {
        try {
            resource.close();
        } catch (Exception e) {
            logger.log(Level.WARNING, "TofeMusic: cleanup failed for module " + owner, e);
        }
    }
}
