package com.tofemusic.core.module;

/**
 * Creates a module instance. The manager calls it on every enable, so a reload
 * always gets a fresh instance instead of reusing objects from the previous
 * activation.
 */
@FunctionalInterface
public interface ModuleFactory {

    TofeModule create() throws Exception;
}
