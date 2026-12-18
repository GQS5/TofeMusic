package com.tofemusic.api.v1;

import java.util.Objects;

/**
 * One service changed availability. Immutable.
 *
 * @param service  the service that changed
 * @param previous the availability before the change
 * @param current  the availability now
 * @since 1.0
 */
public record AvailabilityChange(ServiceType service, Availability previous, Availability current) {

    public AvailabilityChange {
        Objects.requireNonNull(service, "service");
        Objects.requireNonNull(previous, "previous");
        Objects.requireNonNull(current, "current");
    }

    /** True when the service became usable with this change. */
    public boolean becameAvailable() {
        return !previous.isAvailable() && current.isAvailable();
    }

    /** True when the service stopped being usable with this change. */
    public boolean becameUnavailable() {
        return previous.isAvailable() && !current.isAvailable();
    }
}
