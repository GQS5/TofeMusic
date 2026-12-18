package com.example.tofemusicdemo;

import com.tofemusic.api.v1.TofeMusicProvider;
import com.tofemusic.api.v1.defaultmusic.DefaultMusicResult;
import com.tofemusic.api.v1.defaultmusic.DefaultMusicService;
import com.tofemusic.api.v1.defaultmusic.MusicSource;
import com.tofemusic.api.v1.defaultmusic.Resolution;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Optional;
import java.util.UUID;

/** Group mode: assign a world playlist and query what a player hears. */
final class DefaultMusicExample {

    private final Plugin plugin;
    private final TofeMusicProvider tofeMusic;

    DefaultMusicExample(Plugin plugin, TofeMusicProvider tofeMusic) {
        this.plugin = plugin;
        this.tofeMusic = tofeMusic;
    }

    void assignWorld(Player player, String playlist) {
        Optional<DefaultMusicService> found = tofeMusic.defaultMusic();
        if (found.isEmpty()) {
            player.sendMessage(Component.text("Default Music is not available."));
            return;
        }
        UUID worldId = player.getWorld().getUID();
        found.get().setWorldPlaylist(worldId, playlist).thenAccept(result -> {
            String message = switch (result) {
                case DefaultMusicResult.Applied applied -> "World playlist set to "
                        + applied.assignments().forWorld(worldId).orElse("-");
                case DefaultMusicResult.Rejected rejected -> "Not set: " + rejected.reason()
                        + " " + rejected.detail();
                default -> String.valueOf(result);
            };
            player.getScheduler().run(plugin, task -> player.sendMessage(Component.text(message)), null);
        });
    }

    void describe(Player player) {
        Optional<DefaultMusicService> found = tofeMusic.defaultMusic();
        if (found.isEmpty()) {
            player.sendMessage(Component.text("Default Music is not available."));
            return;
        }
        DefaultMusicService defaults = found.get();
        // Queries are in-memory and safe here, on the player's own thread.
        Resolution resolution = defaults.resolve(player.getWorld().getUID());
        String source = defaults.currentSource(player.getUniqueId())
                .map(DefaultMusicExample::describe)
                .orElse("not tracked yet");
        player.sendMessage(Component.text("World default: " + resolution.resolvedPlaylist().orElse("none")
                + " (" + resolution.origin() + "). You hear: " + source));
    }

    private static String describe(MusicSource source) {
        return switch (source.kind()) {
            case REGION -> "region " + source.regionName().orElse("?");
            case DEFAULT -> "default playlist " + source.playlistName().orElse("?");
            case TRANSITIONING -> "a transition" + (source.fading() ? " (fading)" : "");
            case SILENT -> "silence";
            // Kind may gain constants in a minor API version.
            default -> source.kind().name().toLowerCase(java.util.Locale.ROOT);
        };
    }
}
