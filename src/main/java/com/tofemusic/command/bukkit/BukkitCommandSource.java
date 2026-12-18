package com.tofemusic.command.bukkit;

import com.tofemusic.core.command.CommandSource;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Objects;

/** Adapts a Bukkit sender to the core's sender-agnostic source. */
public final class BukkitCommandSource implements CommandSource {

    private final CommandSender sender;

    public BukkitCommandSource(CommandSender sender) {
        this.sender = Objects.requireNonNull(sender, "sender");
    }

    public CommandSender sender() {
        return sender;
    }

    @Override
    public String name() {
        return sender.getName();
    }

    @Override
    public boolean hasPermission(String permission) {
        return sender.hasPermission(permission);
    }

    @Override
    public void sendMessage(String message) {
        sender.sendMessage(message);
    }

    @Override
    public boolean isPlayer() {
        return sender instanceof Player;
    }
}
