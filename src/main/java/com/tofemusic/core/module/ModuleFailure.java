package com.tofemusic.core.module;

/**
 * What went wrong for a module, kept for diagnostics and for the startup
 * failure policy (name, phase, original cause).
 */
public record ModuleFailure(ModuleId moduleId, Phase phase, Throwable cause) {

    public enum Phase {
        CREATE,
        ENABLE,
        DISABLE,
        RELOAD,
        SHUTDOWN
    }

    public ModuleFailure {
        if (cause == null) {
            cause = new IllegalStateException("unknown failure");
        }
    }

    public String describe() {
        return "module " + moduleId + " failed during " + phase + ": " + cause;
    }
}
