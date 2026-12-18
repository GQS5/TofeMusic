package com.tofemusic.command;

import com.tofemusic.messages.Messages;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * {@code /musicdisco}: the retired legacy Music Disco command. The Group
 * module's {@code /music disco} is the only region and session authority, so
 * this command keeps no regions, memberships, sessions, playback or listeners.
 * It only tells the sender where the feature lives now.
 */
public final class LegacyDiscoCommand implements CommandExecutor, TabCompleter {

    private final Messages messages;
    private final BooleanSupplier groupDiscoAvailable;

    public LegacyDiscoCommand(Messages messages, BooleanSupplier groupDiscoAvailable) {
        this.messages = messages;
        this.groupDiscoAvailable = groupDiscoAvailable;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String key = groupDiscoAvailable.getAsBoolean() ? "disco.legacy-moved" : "disco.legacy-unavailable";
        sender.sendMessage(messages.prefixed(key));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }
}
