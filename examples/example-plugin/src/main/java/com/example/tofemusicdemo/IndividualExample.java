package com.example.tofemusicdemo;

import com.tofemusic.api.v1.TofeMusicProvider;
import com.tofemusic.api.v1.individual.IndividualMusicService;
import com.tofemusic.api.v1.individual.IndividualResult;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Optional;
import java.util.UUID;

/** Individual mode: play and stop a song for one player. */
final class IndividualExample {

    private final Plugin plugin;
    private final TofeMusicProvider tofeMusic;

    IndividualExample(Plugin plugin, TofeMusicProvider tofeMusic) {
        this.plugin = plugin;
        this.tofeMusic = tofeMusic;
    }

    void play(Player player, String songId) {
        // Ask for the service each time (cheap): a handle from before a module
        // reload would report UNAVAILABLE.
        Optional<IndividualMusicService> service = tofeMusic.individual();
        if (service.isEmpty()) {
            player.sendMessage(Component.text("Individual playback is not available: "
                    + tofeMusic.availability(com.tofemusic.api.v1.ServiceType.INDIVIDUAL)));
            return;
        }
        // Pass the UUID, never the Player, into the asynchronous API.
        UUID playerId = player.getUniqueId();
        service.get().play(playerId, songId).thenAccept(result -> {
            // This callback runs on a TofeMusic thread. Hop to the player's
            // entity thread before touching the Player (works on Paper and Folia).
            String message = switch (result) {
                case IndividualResult.Playing playing -> "Now playing " + playing.songId();
                case IndividualResult.Rejected rejected -> switch (rejected.reason()) {
                    case UNKNOWN_SONG -> "No song called " + rejected.detail();
                    case PLAYER_OFFLINE -> null; // nobody to tell
                    case UNAVAILABLE -> "Music is restarting, try again.";
                    default -> "Could not play: " + rejected.reason();
                };
                default -> "Unexpected result " + result;
            };
            if (message != null) {
                player.getScheduler().run(plugin, task -> player.sendMessage(Component.text(message)), null);
            }
        });
    }

    void stop(Player player) {
        // Read plain values on the player's thread; the callback uses only them.
        UUID playerId = player.getUniqueId();
        String name = player.getName();
        tofeMusic.individual().ifPresent(service -> service.stop(playerId)
                .thenAccept(result -> {
                    if (!result.isSuccess()) {
                        plugin.getLogger().info("Stop for " + name + ": " + result);
                    }
                }));
    }
}
