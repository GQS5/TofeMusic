package com.tofemusic.platform;

import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

public final class PaperPlatformScheduler implements PlatformScheduler {

    private final Plugin plugin;

    public PaperPlatformScheduler(Plugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public Task runRepeating(Runnable task, long periodTicks) {
        var bukkitTask = plugin.getServer().getScheduler()
                .runTaskTimer(plugin, task, 1L, periodTicks);
        return bukkitTask::cancel;
    }

    @Override
    public void runOnMain(Runnable task) {
        if (plugin.getServer().isPrimaryThread()) {
            task.run();
        } else {
            plugin.getServer().getScheduler().runTask(plugin, task);
        }
    }

    @Override
    public void runOnEntity(Entity entity, Runnable task) {
        runOnMain(task);
    }

    @Override
    public Task runOnEntityLater(Entity entity, long delayTicks, Runnable task, Runnable retired) {
        var bukkitTask = plugin.getServer().getScheduler()
                .runTaskLater(plugin, task, Math.max(1L, delayTicks));
        return bukkitTask::cancel;
    }
}
