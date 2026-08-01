package com.tofemusic.platform;

import org.bukkit.plugin.Plugin;

public final class Platforms {

    private Platforms() {
    }

    public static PlatformScheduler create(Plugin plugin) {
        return isFolia() ? new FoliaPlatformScheduler(plugin) : new PaperPlatformScheduler(plugin);
    }

    public static boolean isFolia() {
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }
}
