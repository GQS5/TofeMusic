package com.tofemusic.api.v1;

/**
 * Why a service can or cannot be used right now. Returned by
 * {@link TofeMusicProvider#availability(ServiceType)} and carried by
 * {@link AvailabilityListener} events.
 *
 * <p>New constants may be added in a minor API version; keep a
 * {@code default} branch when switching on this enum.</p>
 *
 * @since 1.0
 */
public enum Availability {

    /** The service is enabled; the provider returns a live handle. */
    AVAILABLE,

    /**
     * The service belongs to the other music mode (for example
     * {@link ServiceType#GROUP} while the server runs in
     * {@link MusicMode#INDIVIDUAL} mode). It will not appear until the operator
     * changes the configuration and restarts.
     */
    INACTIVE_MODE,

    /**
     * The service belongs to the active mode, but its module is disabled,
     * failed to start or is reloading. It may become available again; listen
     * with {@link TofeMusicProvider#addAvailabilityListener}.
     */
    MODULE_DISABLED,

    /** TofeMusic is shutting down or disabled. The provider is permanently closed. */
    PLUGIN_DISABLED;

    public boolean isAvailable() {
        return this == AVAILABLE;
    }
}
