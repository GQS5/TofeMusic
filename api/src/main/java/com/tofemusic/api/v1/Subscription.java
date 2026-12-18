package com.tofemusic.api.v1;

/**
 * A registered listener. Cancel it when your plugin no longer needs the
 * events, at the latest in your plugin's {@code onDisable}.
 *
 * <p>TofeMusic cancels a subscription by itself when the service it belongs to
 * becomes unavailable (module disabled or reloaded, plugin shutdown). A
 * cancelled subscription never delivers another event and is never
 * re-activated: after a module comes back, subscribe again on the new
 * handle.</p>
 *
 * <p>Thread-safe and idempotent: {@link #unsubscribe()} may be called from any
 * thread, any number of times.</p>
 *
 * @since 1.0
 */
public interface Subscription extends AutoCloseable {

    /** Stops delivery. Safe to call more than once. */
    void unsubscribe();

    /** True until {@link #unsubscribe()} is called or the service goes away. */
    boolean isActive();

    /** Same as {@link #unsubscribe()}; lets a subscription live in try-with-resources. */
    @Override
    default void close() {
        unsubscribe();
    }
}
