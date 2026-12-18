package com.tofemusic.api.v1;

/**
 * Common contract of every public TofeMusic service handle.
 *
 * <h2>Handle lifecycle</h2>
 * <p>A handle is bound to one activation of a module. It is valid from the
 * moment the provider returns it until that module is disabled or reloaded,
 * or TofeMusic shuts down. After that, {@link #isAvailable()} is
 * {@code false} forever, even if the module comes back: a re-enabled module
 * gets a new handle. This guarantees you never hold an apparently valid but
 * stale service.</p>
 *
 * <ul>
 *   <li>Operations that return a result complete with an {@code UNAVAILABLE}
 *       rejection on an invalid handle; they never throw.</li>
 *   <li>Query methods throw {@link ServiceUnavailableException} on an invalid
 *       handle.</li>
 *   <li>Listener subscriptions made through the handle are cancelled when it
 *       becomes invalid.</li>
 * </ul>
 *
 * <p>Do not cache handles across your own plugin reloads; caching for the
 * lifetime of your plugin is fine if you react to
 * {@link AvailabilityListener} events.</p>
 *
 * @since 1.0
 */
public interface MusicService {

    /** Which service this handle belongs to. */
    ServiceType type();

    /** True while the handle is bound to the running module. Thread-safe and non-blocking. */
    boolean isAvailable();
}
