package com.tofemusic.modules.group;

import com.tofemusic.platform.PlatformScheduler;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Production {@link TransitionScheduler}: resolves the player from the online
 * snapshot and hands every task to the platform's entity scheduler, so work
 * follows the player between regions and is retired with the entity.
 *
 * <p>The supplier is only read for a player lookup; no {@code Player} state is
 * touched here. Tasks themselves run on the entity thread.</p>
 */
public final class EntityTransitionScheduler implements TransitionScheduler {

    private final PlatformScheduler platform;
    private final Supplier<Collection<? extends Player>> onlinePlayers;

    public EntityTransitionScheduler(PlatformScheduler platform,
                                     Supplier<Collection<? extends Player>> onlinePlayers) {
        this.platform = platform;
        this.onlinePlayers = onlinePlayers == null ? java.util.List::of : onlinePlayers;
    }

    @Override
    public void run(UUID playerId, Runnable task, Runnable retired) {
        Player player = find(playerId);
        if (player == null) {
            if (retired != null) {
                retired.run();
            }
            return;
        }
        platform.runOnEntity(player, task, retired);
    }

    @Override
    public Task schedule(UUID playerId, long delayMillis, Runnable task, Runnable retired) {
        Player player = find(playerId);
        if (player == null) {
            if (retired != null) {
                retired.run();
            }
            return () -> {
            };
        }
        long ticks = Math.max(1L, (Math.max(0L, delayMillis) + 49L) / 50L);
        PlatformScheduler.Task handle = platform.runOnEntityLater(player, ticks, task, retired);
        return handle == null ? () -> {
        } : handle::cancel;
    }

    private Player find(UUID playerId) {
        if (playerId == null) {
            return null;
        }
        for (Player player : onlinePlayers.get()) {
            if (playerId.equals(player.getUniqueId())) {
                return player;
            }
        }
        return null;
    }
}
