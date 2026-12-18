package com.tofemusic.core.module;

/**
 * A feature unit managed by {@link ModuleManager}. Implementations receive a
 * fresh {@link ModuleContext} on every activation; after {@code onDisable}
 * returns, that context is closed and must not be used again.
 *
 * <p>The manager owns the lifecycle: a module never enables or disables itself
 * or another module directly.</p>
 */
public interface TofeModule {

    ModuleDescriptor descriptor();

    /**
     * Activates the module. Everything the module allocates must be registered
     * through {@code context} (services, resources, commands) so a failure or a
     * later disable can clean it up.
     */
    void onEnable(ModuleContext context) throws Exception;

    /** Releases module-specific state. Registered resources are closed by the manager. */
    default void onDisable(ModuleContext context) {
    }
}
