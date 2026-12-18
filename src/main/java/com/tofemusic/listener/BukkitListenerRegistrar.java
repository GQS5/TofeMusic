package com.tofemusic.listener;

import com.tofemusic.core.listener.ListenerRegistrar;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.util.Objects;

/** Bukkit implementation of the module listener seam. */
public final class BukkitListenerRegistrar implements ListenerRegistrar {

    private final Plugin plugin;

    public BukkitListenerRegistrar(Plugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
    }

    @Override
    public AutoCloseable register(Object listener) {
        if (!(listener instanceof Listener bukkitListener)) {
            throw new IllegalArgumentException("Not a Bukkit listener: "
                    + (listener == null ? "null" : listener.getClass().getName()));
        }
        plugin.getServer().getPluginManager().registerEvents(bukkitListener, plugin);
        return () -> HandlerList.unregisterAll(bukkitListener);
    }
}
