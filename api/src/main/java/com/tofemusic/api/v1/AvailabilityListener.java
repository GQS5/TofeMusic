package com.tofemusic.api.v1;

/**
 * Notified when a service appears or disappears: a module was enabled,
 * disabled or reloaded, or TofeMusic shut down.
 *
 * <h2>Callback context</h2>
 * <p>Runs synchronously on the thread that changed the module state: the
 * server's main thread on Paper, the global region thread on Folia (plugin
 * enable/disable and module reload run there). It never runs on a player's
 * entity thread. Keep it short, do not block, and schedule any
 * {@code Player} work yourself. An exception thrown here is logged by
 * TofeMusic and does not affect other listeners.</p>
 *
 * <p>When a service becomes unavailable every handle previously returned for
 * it is already invalid before this callback runs, and its listener
 * subscriptions are already cancelled. When it becomes available again, ask
 * the provider for a new handle.</p>
 *
 * @since 1.0
 */
@FunctionalInterface
public interface AvailabilityListener {

    void onAvailabilityChanged(AvailabilityChange change);
}
