package com.tofemusic.core.service;

import com.tofemusic.core.module.ModuleId;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The internal service bus. Every service is owned by the module that
 * registered it; disabling that module removes all of its services, so a
 * consumer can never keep using a service from a disabled module through this
 * registry.
 *
 * <p>Change listeners are told after a service was added or removed, outside
 * the registry lock. The public API bridge uses them to invalidate external
 * handles the moment a module goes away.</p>
 */
public final class ServiceRegistry {

    private static final Logger LOGGER = Logger.getLogger(ServiceRegistry.class.getName());

    private final Map<Class<?>, Registration> services = new HashMap<>();
    private final List<Runnable> changeListeners = new CopyOnWriteArrayList<>();

    public <T> void register(ModuleId owner, Class<T> type, T service) {
        registerLocked(owner, type, service);
        fireChanged();
    }

    private synchronized <T> void registerLocked(ModuleId owner, Class<T> type, T service) {
        if (owner == null || type == null || service == null) {
            throw new IllegalArgumentException("owner, type and service are required");
        }
        if (!type.isInstance(service)) {
            throw new IllegalArgumentException("Service " + service.getClass().getName()
                    + " does not implement " + type.getName());
        }
        Registration existing = services.get(type);
        if (existing != null) {
            throw new IllegalStateException("Service " + type.getSimpleName()
                    + " is already provided by module " + existing.owner());
        }
        services.put(type, new Registration(owner, service));
    }

    public synchronized <T> Optional<T> find(Class<T> type) {
        Registration registration = services.get(type);
        return registration == null ? Optional.empty() : Optional.of(type.cast(registration.service()));
    }

    public synchronized <T> T require(Class<T> type) {
        return find(type).orElseThrow(() -> new IllegalStateException(
                "No enabled module provides " + (type == null ? "null" : type.getSimpleName())));
    }

    /** The module that currently owns the service, if any. */
    public synchronized Optional<ModuleId> ownerOf(Class<?> type) {
        Registration registration = services.get(type);
        return registration == null ? Optional.empty() : Optional.of(registration.owner());
    }

    /** Removes every service registered by the module (called on disable). */
    public void removeAll(ModuleId owner) {
        boolean removed;
        synchronized (this) {
            removed = services.values().removeIf(registration -> registration.owner().equals(owner));
        }
        if (removed) {
            fireChanged();
        }
    }

    public synchronized Set<Class<?>> typesOf(ModuleId owner) {
        Set<Class<?>> types = new HashSet<>();
        for (Map.Entry<Class<?>, Registration> entry : services.entrySet()) {
            if (entry.getValue().owner().equals(owner)) {
                types.add(entry.getKey());
            }
        }
        return types;
    }

    public synchronized int size() {
        return services.size();
    }

    /**
     * Runs {@code listener} after every registration and removal, on the thread
     * that made the change, outside the registry lock.
     */
    public void addChangeListener(Runnable listener) {
        if (listener != null) {
            changeListeners.add(listener);
        }
    }

    public void removeChangeListener(Runnable listener) {
        changeListeners.remove(listener);
    }

    private void fireChanged() {
        for (Runnable listener : changeListeners) {
            try {
                listener.run();
            } catch (RuntimeException e) {
                LOGGER.log(Level.WARNING, "TofeMusic: service change listener failed", e);
            }
        }
    }

    private record Registration(ModuleId owner, Object service) {
    }
}
