package com.tofemusic.api.v1;

import java.util.Objects;

/**
 * Thrown by a query method (one that returns a value directly, not a result
 * stage) when its service handle is no longer usable: the module was disabled
 * or reloaded, or TofeMusic shut down.
 *
 * <p>Operations that return a result never throw this; they complete with an
 * explicit {@code UNAVAILABLE} rejection instead. Check
 * {@link MusicService#isAvailable()} before a query, or catch this exception,
 * then ask the provider for a fresh handle.</p>
 *
 * @since 1.0
 */
public class ServiceUnavailableException extends IllegalStateException {

    private static final long serialVersionUID = 1L;

    private final transient ServiceType service;

    public ServiceUnavailableException(ServiceType service) {
        super("TofeMusic " + Objects.requireNonNull(service, "service")
                + " service is no longer available; obtain a new handle from TofeMusicProvider");
        this.service = service;
    }

    /** The service the stale handle belonged to. */
    public ServiceType service() {
        return service;
    }
}
