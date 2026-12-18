package com.tofemusic.core.command;

import java.util.List;

/**
 * Receives the full command set whenever it changes. The core implementation
 * is a thin Bukkit adapter that keeps the server command map in sync; tests
 * use recorded fakes.
 *
 * <p>{@link #sync(List)} is called on the thread that changed the registry
 * (normally the server thread during module enable/disable). An implementation
 * that needs another thread must schedule itself.</p>
 */
public interface CommandBackend {

    void sync(List<CommandSpec> commands);
}
