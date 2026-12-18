package com.tofemusic.platform;

import org.bukkit.entity.Entity;

public interface PlatformScheduler {

    interface Task {
        void cancel();
    }

    Task runRepeating(Runnable task, long periodTicks);

    void runOnMain(Runnable task);

    void runOnEntity(Entity entity, Runnable task);

    /**
     * Runs {@code task} on the entity's owning thread, invoking
     * {@code retired} if the entity is removed before the task could run.
     * Platforms without entity ownership (Paper) simply run the task on the
     * main thread and ignore {@code retired}.
     */
    default void runOnEntity(Entity entity, Runnable task, Runnable retired) {
        runOnEntity(entity, task);
    }

    /**
     * Runs {@code task} on the entity's owning thread after {@code delayTicks}.
     * The default executes immediately through {@link #runOnEntity} so simple
     * test and legacy platforms stay deterministic; Paper and Folia override it
     * with a real delayed entity task.
     */
    default Task runOnEntityLater(Entity entity, long delayTicks, Runnable task, Runnable retired) {
        runOnEntity(entity, task, retired);
        return () -> {
        };
    }

    default Task runOnEntityLater(Entity entity, long delayTicks, Runnable task) {
        return runOnEntityLater(entity, delayTicks, task, null);
    }
}
