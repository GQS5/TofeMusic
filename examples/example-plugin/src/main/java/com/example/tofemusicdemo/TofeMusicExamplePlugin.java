package com.example.tofemusicdemo;

import com.tofemusic.api.v1.ApiVersion;
import com.tofemusic.api.v1.AvailabilityChange;
import com.tofemusic.api.v1.Subscription;
import com.tofemusic.api.v1.TofeMusicProvider;
import net.kyori.adventure.text.Component;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Example integration. It uses only {@code com.tofemusic.api.v1} and the
 * Paper/Folia API: no TofeMusic implementation class is imported.
 */
public final class TofeMusicExamplePlugin extends JavaPlugin {

    private TofeMusicProvider tofeMusic;
    private Subscription availability;
    private IndividualExample individual;
    private GroupExample group;
    private DefaultMusicExample defaultMusic;

    @Override
    public void onEnable() {
        // 1. Discover the API through Bukkit's ServicesManager.
        RegisteredServiceProvider<TofeMusicProvider> registration =
                getServer().getServicesManager().getRegistration(TofeMusicProvider.class);
        if (registration == null) {
            getLogger().warning("TofeMusic is not enabled; the integration stays off.");
            return;
        }
        tofeMusic = registration.getProvider();

        // 2. Check the contract version this plugin was written for.
        ApiVersion version = tofeMusic.apiVersion();
        if (!version.isAtLeast(1, 0)) {
            getLogger().warning("TofeMusic API " + version + " is not compatible with 1.0; integration off.");
            tofeMusic = null;
            return;
        }
        getLogger().info("TofeMusic API " + version + " found, mode "
                + tofeMusic.activeMode().map(Enum::name).orElse("none"));

        individual = new IndividualExample(this, tofeMusic);
        group = new GroupExample(this, tofeMusic);
        defaultMusic = new DefaultMusicExample(this, tofeMusic);

        // 3. React to modules being disabled, reloaded or enabled again.
        availability = tofeMusic.addAvailabilityListener(this::onAvailabilityChanged);
        group.subscribe();

        PluginCommand command = getCommand("tmexample");
        if (command != null) {
            command.setExecutor(this);
        }
    }

    @Override
    public void onDisable() {
        // Always release what you registered. TofeMusic also cancels these when
        // it disables, so calling unsubscribe twice is safe.
        if (group != null) {
            group.unsubscribe();
        }
        if (availability != null) {
            availability.unsubscribe();
        }
        tofeMusic = null;
    }

    private void onAvailabilityChanged(AvailabilityChange change) {
        getLogger().info("TofeMusic " + change.service() + ": " + change.previous() + " -> " + change.current());
        // Handles of a disabled module are already invalid here, and their
        // subscriptions cancelled. Subscribe again once Group is back.
        if (change.becameAvailable() && group != null) {
            group.subscribe();
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Players only."));
            return true;
        }
        if (tofeMusic == null || !tofeMusic.isEnabled()) {
            player.sendMessage(Component.text("TofeMusic is not available."));
            return true;
        }
        if (args.length == 0) {
            return false;
        }
        switch (args[0].toLowerCase(java.util.Locale.ROOT)) {
            case "play" -> {
                if (args.length < 2) {
                    return false;
                }
                individual.play(player, args[1]);
            }
            case "stop" -> individual.stop(player);
            case "region" -> {
                if (args.length < 2) {
                    return false;
                }
                group.createAroundAndStart(player, args[1], args.length > 2 ? args[2] : null);
            }
            case "world" -> {
                if (args.length < 2) {
                    return false;
                }
                defaultMusic.assignWorld(player, args[1]);
            }
            case "source" -> defaultMusic.describe(player);
            default -> {
                return false;
            }
        }
        return true;
    }
}
