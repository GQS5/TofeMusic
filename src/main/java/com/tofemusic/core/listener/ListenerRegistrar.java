package com.tofemusic.core.listener;

/**
 * Registers platform event listeners on behalf of a module. The core stays
 * platform-free: the Bukkit adapter implements this, and a module receives it
 * through its {@code ModuleContext}. The returned handle unregisters exactly
 * that listener; modules track it as a resource so it is released on disable.
 */
public interface ListenerRegistrar {

    /** No-op registrar for tests and headless environments. */
    ListenerRegistrar NONE = listener -> () -> {
    };

    /**
     * Registers one listener object. Must be called on the platform thread
     * that owns event registration (the server thread during module enable).
     */
    AutoCloseable register(Object listener);
}
