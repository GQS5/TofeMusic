package com.tofemusic.platform;

import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

public final class FoliaPlatformScheduler implements PlatformScheduler {

    private final Plugin plugin;

    public FoliaPlatformScheduler(Plugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public Task runRepeating(Runnable task, long periodTicks) {
        var scheduledTask = plugin.getServer().getGlobalRegionScheduler()
                .runAtFixedRate(plugin, ignored -> task.run(), 1, periodTicks);
        return scheduledTask::cancel;
    }

    @Override
    public void runOnMain(Runnable task) {
        plugin.getServer().getGlobalRegionScheduler().run(plugin, ignored -> task.run());
    }

    @Override
    public void runOnEntity(Entity entity, Runnable task) {
        runOnEntity(entity, task, null);
    }

    @Override
    public void runOnEntity(Entity entity, Runnable task, Runnable retired) {
        entity.getScheduler().run(plugin,
                ignored -> task.run(),
                retired);
    }
}
