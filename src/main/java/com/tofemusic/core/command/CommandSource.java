package com.tofemusic.core.command;

/**
 * Who ran a command. The core never touches Bukkit's sender types directly;
 * the plugin adapter implements this over a command sender.
 */
public interface CommandSource {

    String name();

    boolean hasPermission(String permission);

    void sendMessage(String message);

    /** True for a player sender; console and other senders are false by default. */
    default boolean isPlayer() {
        return false;
    }
}
