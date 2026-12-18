package com.example.tofemusicdemo;

import com.tofemusic.api.v1.RepeatMode;
import com.tofemusic.api.v1.Subscription;
import com.tofemusic.api.v1.TofeMusicProvider;
import com.tofemusic.api.v1.group.GroupListener;
import com.tofemusic.api.v1.group.GroupMusicService;
import com.tofemusic.api.v1.group.GroupResult;
import com.tofemusic.api.v1.group.MembershipChange;
import com.tofemusic.api.v1.group.PlaybackMode;
import com.tofemusic.api.v1.group.RegionBounds;
import com.tofemusic.api.v1.group.RegionStatus;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionStage;

/** Group mode: create or inspect a region, assign a playlist, start it, listen for changes. */
final class GroupExample {

    private final Plugin plugin;
    private final TofeMusicProvider tofeMusic;
    private volatile Subscription subscription;

    GroupExample(Plugin plugin, TofeMusicProvider tofeMusic) {
        this.plugin = plugin;
        this.tofeMusic = tofeMusic;
    }

    /** Listens for session and participant changes while the Group service exists. */
    void subscribe() {
        Subscription current = subscription;
        if (current != null && current.isActive()) {
            return;
        }
        tofeMusic.group().ifPresent(group -> subscription = group.addListener(new GroupListener() {
            @Override
            public void onSessionChanged(RegionStatus status) {
                // Runs on a TofeMusic or region thread: log only, never block.
                plugin.getLogger().info("Region " + status.region() + " active=" + status.sessionActive()
                        + " song=" + status.song().orElse("-") + " listeners=" + status.participantCount());
            }

            @Override
            public void onMembershipChanged(MembershipChange change) {
                plugin.getLogger().info(change.playerId() + ": " + change.previous().orElse("-")
                        + " -> " + change.current().orElse("-") + (change.quit() ? " (quit)" : ""));
            }
        }));
    }

    void unsubscribe() {
        Subscription current = subscription;
        if (current != null) {
            current.unsubscribe();
        }
    }

    /**
     * Inspects the named region, or creates a 9x5x9 region around the player,
     * then assigns the playlist (if given) and starts it.
     */
    void createAroundAndStart(Player player, String name, String playlist) {
        Optional<GroupMusicService> found = tofeMusic.group();
        if (found.isEmpty()) {
            player.sendMessage(Component.text("Group mode is not active."));
            return;
        }
        GroupMusicService group = found.get();

        // Read everything from the Player now, on its own thread; the
        // asynchronous chain below uses plain values only.
        Location location = player.getLocation();
        UUID worldId = location.getWorld().getUID();
        int x = location.getBlockX();
        int y = location.getBlockY();
        int z = location.getBlockZ();

        CompletionStage<GroupResult> ready = group.region(name).isPresent()
                ? java.util.concurrent.CompletableFuture.completedFuture(
                        new GroupResult.RegionSaved(group.region(name).get()))
                : group.createRegion(name, worldId, RegionBounds.between(x - 4, y - 2, z - 4, x + 4, y + 2, z + 4),
                        PlaybackMode.SYNC, null, RepeatMode.ALL);

        ready.thenCompose(created -> {
                    if (!created.isSuccess() || playlist == null) {
                        return java.util.concurrent.CompletableFuture.completedFuture(created);
                    }
                    return group.assignPlaylist(name, playlist);
                })
                .thenCompose(assigned -> assigned.isSuccess()
                        ? group.start(name)
                        : java.util.concurrent.CompletableFuture.completedFuture(assigned))
                .thenAccept(result -> {
                    String message = result instanceof GroupResult.Rejected rejected
                            ? "Region " + name + ": " + rejected.reason() + " " + rejected.detail()
                            : "Region " + name + " is playing.";
                    player.getScheduler().run(plugin, task -> player.sendMessage(Component.text(message)), null);
                });
    }
}
