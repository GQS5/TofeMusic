package com.tofemusic.core.module;

/** A module lifecycle failure, carrying the module, phase and original cause. */
public class ModuleException extends RuntimeException {

    private final ModuleFailure failure;

    public ModuleException(ModuleFailure failure) {
        super(failure.describe(), failure.cause());
        this.failure = failure;
    }

    public ModuleException(ModuleFailure failure, String message) {
        super(message, failure.cause());
        this.failure = failure;
    }

    public ModuleFailure failure() {
        return failure;
    }
}
