package com.tofemusic.core.module;

/**
 * A module failed while the plugin was starting. The plugin must not continue
 * half-enabled: it logs this, shuts the core down and disables itself.
 */
public final class ModuleStartupException extends ModuleException {

    public ModuleStartupException(ModuleFailure failure) {
        super(failure, "TofeMusic could not start: " + failure.describe());
    }
}
