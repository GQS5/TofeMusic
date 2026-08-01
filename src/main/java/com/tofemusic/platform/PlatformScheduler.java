package com.tofemusic.platform;

import org.bukkit.entity.Entity;

public interface PlatformScheduler {

    interface Task {
        void cancel();
    }

    Task runRepeating(Runnable task, long periodTicks);

    void runOnMain(Runnable task);

    void runOnEntity(Entity entity, Runnable task);
}
