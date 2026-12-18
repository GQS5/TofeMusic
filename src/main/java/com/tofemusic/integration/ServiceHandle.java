package com.tofemusic.integration;

import com.tofemusic.api.v1.MusicService;
import com.tofemusic.api.v1.ServiceType;
import com.tofemusic.api.v1.ServiceUnavailableException;
import com.tofemusic.api.v1.Subscription;
import com.tofemusic.core.service.ServiceRegistry;

import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * One external handle bound to one internal service instance (one module
 * activation). The handle is valid while the registry still holds exactly that
 * instance; once the module is disabled or reloaded it is invalid forever, so
 * an external plugin can never keep calling a stale implementation.
 *
 * @param <S> the internal service type
 */
abstract class ServiceHandle<S> implements MusicService {

    private final ServiceType type;
    private final Class<S> internalType;
    private final S bound;
    private final ServiceRegistry registry;
    protected final Logger logger;
    private final AtomicBoolean valid = new AtomicBoolean(true);
    private final Set<HandleSubscription> subscriptions = ConcurrentHashMap.newKeySet();

    ServiceHandle(ServiceType type, Class<S> internalType, S bound, ServiceRegistry registry,
                  Logger logger) {
        this.type = type;
        this.internalType = internalType;
        this.bound = bound;
        this.registry = registry;
        this.logger = logger;
    }

    @Override
    public final ServiceType type() {
        return type;
    }

    @Override
    public final boolean isAvailable() {
        return live().isPresent();
    }

    /** The internal service when this handle is still current. */
    final Optional<S> live() {
        if (!valid.get()) {
            return Optional.empty();
        }
        if (registry.find(internalType).orElse(null) != bound) {
            invalidate();
            return Optional.empty();
        }
        return Optional.of(bound);
    }

    /** For queries: the internal service, or the documented exception. */
    final S require() {
        return live().orElseThrow(() -> new ServiceUnavailableException(type));
    }

    final boolean isBoundTo(Object service) {
        return bound == service;
    }

    final boolean isValid() {
        return valid.get();
    }

    /** Marks the handle stale and cancels every subscription made through it. Idempotent. */
    final void invalidate() {
        if (valid.compareAndSet(true, false)) {
            for (HandleSubscription subscription : Set.copyOf(subscriptions)) {
                subscription.unsubscribe();
            }
        }
    }

    final int activeSubscriptions() {
        return subscriptions.size();
    }

    /**
     * Registers an internal listener for the lifetime of the handle. Returns an
     * inactive subscription when the handle is already invalid.
     */
    final <L> Subscription subscribe(Function<Subscription, L> factory,
                                     java.util.function.Consumer<L> add,
                                     java.util.function.Consumer<L> remove) {
        if (live().isEmpty()) {
            return HandleSubscription.inactive();
        }
        java.util.concurrent.atomic.AtomicReference<L> registered = new java.util.concurrent.atomic.AtomicReference<>();
        HandleSubscription subscription = new HandleSubscription(() -> {
            L listener = registered.getAndSet(null);
            if (listener != null) {
                remove.accept(listener);
            }
        }, subscriptions::remove);
        L listener = factory.apply(subscription);
        registered.set(listener);
        subscriptions.add(subscription);
        add.accept(listener);
        // Lost a race with invalidate(): cancel what was just registered.
        if (!valid.get()) {
            subscription.unsubscribe();
        }
        return subscription;
    }

    /** Runs a consumer callback, isolating TofeMusic from its failures. */
    final void deliver(Subscription subscription, String what, Runnable callback) {
        if (!subscription.isActive()) {
            return;
        }
        try {
            callback.run();
        } catch (RuntimeException | LinkageError e) {
            logger.log(Level.WARNING, "TofeMusic API: a " + type + " listener failed in " + what, e);
        }
    }

    /**
     * Adapts an internal future: maps the value, turns an exceptional
     * completion into an explicit failure result, and hides the completable
     * side from the caller.
     */
    static <I, R> CompletionStage<R> adapt(CompletableFuture<I> internal, Function<I, R> mapper,
                                           Function<Throwable, R> failure) {
        if (internal == null) {
            return CompletableFuture.completedFuture(failure.apply(
                    new IllegalStateException("no result"))).minimalCompletionStage();
        }
        return internal.handle((value, error) -> {
            if (error != null) {
                return failure.apply(unwrap(error));
            }
            if (value == null) {
                return failure.apply(new IllegalStateException("no result"));
            }
            try {
                return mapper.apply(value);
            } catch (RuntimeException e) {
                return failure.apply(e);
            }
        }).minimalCompletionStage();
    }

    static <R> CompletionStage<R> done(R value) {
        return CompletableFuture.completedFuture(value).minimalCompletionStage();
    }

    static Throwable unwrap(Throwable error) {
        Throwable current = error;
        while ((current instanceof java.util.concurrent.CompletionException
                || current instanceof java.util.concurrent.ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    static String describe(Throwable error) {
        String message = error.getMessage();
        return error.getClass().getSimpleName() + (message == null ? "" : ": " + message);
    }

    static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    /** A cancellable subscription; unregisters its internal listener exactly once. */
    static final class HandleSubscription implements Subscription {

        private final AtomicBoolean active;
        private final Runnable unregister;
        private final java.util.function.Consumer<HandleSubscription> onEnd;

        private HandleSubscription(Runnable unregister,
                                   java.util.function.Consumer<HandleSubscription> onEnd) {
            this.active = new AtomicBoolean(true);
            this.unregister = unregister;
            this.onEnd = onEnd;
        }

        static HandleSubscription inactive() {
            HandleSubscription subscription = new HandleSubscription(() -> {
            }, ignored -> {
            });
            subscription.active.set(false);
            return subscription;
        }

        @Override
        public void unsubscribe() {
            if (active.compareAndSet(true, false)) {
                try {
                    unregister.run();
                } finally {
                    onEnd.accept(this);
                }
            }
        }

        @Override
        public boolean isActive() {
            return active.get();
        }
    }
}
