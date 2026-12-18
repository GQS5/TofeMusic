package com.tofemusic.core.mode;

/**
 * The service a mode module provides while it is enabled. Consumers ask the
 * service registry for it; when the module is disabled the service is gone.
 */
@FunctionalInterface
public interface MusicModeService {

    MusicMode mode();
}
