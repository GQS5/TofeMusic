package com.tofemusic.gui.input;

import com.tofemusic.platform.PlatformScheduler;
import org.bukkit.entity.Entity;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Constructor and lifecycle checks that need no server runtime; the actual
 * inventory/event flow is exercised on a real Paper/Folia server.
 */
class BukkitAnvilPromptTest {

    private static final PlatformScheduler DIRECT = new PlatformScheduler() {
        @Override
        public Task runRepeating(Runnable task, long periodTicks) {
            return () -> {
            };
        }

        @Override
        public void runOnMain(Runnable task) {
            task.run();
        }

        @Override
        public void runOnEntity(Entity entity, Runnable task) {
            task.run();
        }
    };

    @Test
    void startsClosedForAnyPlayer() {
        BukkitAnvilPrompt prompt = new BukkitAnvilPrompt(DIRECT);
        assertFalse(prompt.isOpen(UUID.randomUUID()));
    }

    @Test
    void closeWithoutOpenIsNoOp() {
        BukkitAnvilPrompt prompt = new BukkitAnvilPrompt(DIRECT);
        prompt.close(UUID.randomUUID());
        assertFalse(prompt.isOpen(UUID.randomUUID()));
    }

    @Test
    void closeClearsPendingSession() {
        BukkitAnvilPrompt prompt = new BukkitAnvilPrompt(DIRECT);
        UUID id = UUID.randomUUID();
        prompt.close(id);
        prompt.close(id);
        assertFalse(prompt.isOpen(id));
    }
}
