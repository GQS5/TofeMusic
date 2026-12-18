package com.tofemusic.gui;

import com.tofemusic.gui.admin.AdminMenus;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.render.MenuPageDiff;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.test.FakePlayer;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Performance measurements (spec 13/14). Budgets are generous so the suite is
 * stable on slow CI machines; the printed numbers are what the report quotes.
 */
class GuiPerformanceTest {

    @Test
    void aProgressTickRewritesOnlyAFewSlots() {
        FakePlayer player = FakePlayer.of();
        Phase7Fakes.FakeIndividual individual = new Phase7Fakes.FakeIndividual();
        PlayerGuiController controller = Phase7Fakes.playerController(
                Phase7Fakes.services(individual, null, null, null), new GuiTestSupport.FakeMusicAPI(),
                new GuiTestSupport.FakeFavoritesAPI(), new GuiTestSupport.FakeStatsAPI(),
                new GuiTestSupport.FakeSettingsAPI(), GuiTestSupport.DIRECT);
        PlayerGui gui = new PlayerGui(player.player());
        MenuPage seed = GuiTestSupport.pageFor("now-playing");
        gui.setView("now-playing");
        gui.stack().push("now-playing");
        gui.setCurrentPage(seed);

        individual.playing("song", PlaybackState.PLAYING, 10, 100, List.of("a", "b"), 1);
        controller.refreshLive(player.player(), gui);
        MenuPage before = gui.currentPage();
        individual.playing("song", PlaybackState.PLAYING, 11, 100, List.of("a", "b"), 1);
        controller.refreshLive(player.player(), gui);
        MenuPage after = gui.currentPage();

        int changed = MenuPageDiff.changedSlots(before, after).size();
        System.out.println("[perf] now-playing progress tick rewrites " + changed + " of 54 slots");
        assertTrue(changed <= 4, "only the progress/bar slots change per tick, was " + changed);
    }

    @Test
    void tickCostScalesWithOpenSessionsNotOnlinePlayers() {
        Phase7Fakes.CountingScheduler scheduler = new Phase7Fakes.CountingScheduler();
        Phase7Fakes.FakeIndividual individual = new Phase7Fakes.FakeIndividual();
        Map<UUID, org.bukkit.entity.Player> online = new HashMap<>();
        GuiManager manager = new GuiManager(new GuiTestSupport.FakeMusicAPI(), new GuiTestSupport.FakePlaylistAPI(),
                scheduler, GuiTestSupport.MESSAGES, GuiTestSupport.SETTINGS, Logger.getLogger("perf"),
                new GuiTestSupport.FakeFavoritesAPI(), new GuiTestSupport.FakeStatsAPI(),
                new GuiTestSupport.FakeSettingsAPI(), Phase7Fakes.services(individual, null, null, null),
                "BLAZE_ROD", online::get);
        for (int i = 0; i < 500; i++) {
            FakePlayer p = FakePlayer.of();
            online.put(p.id(), p.player());
            if (i < 20) {
                PlayerGui gui = new PlayerGui(p.player());
                MenuPage page = GuiTestSupport.pageFor("main");
                gui.setView("main");
                gui.stack().push("main");
                gui.setCurrentPage(page);
                manager.registerGui(p.player(), gui);
            }
        }

        long start = System.nanoTime();
        manager.tickLiveGui();
        long micros = (System.nanoTime() - start) / 1_000;

        System.out.println("[perf] tick over 20 open GUIs / 500 online: " + scheduler.entityTasks.get()
                + " entity tasks, " + micros + " µs");
        assertTrue(scheduler.entityTasks.get() <= 40, "tasks follow open GUIs (20), not players (500)");
        assertEquals(0, scheduler.repeating.get());
    }

    @Test
    void adminScreensRenderQuicklyWithManyRegions() {
        Phase7Fakes.FakeGroup group = new Phase7Fakes.FakeGroup();
        UUID world = UUID.randomUUID();
        for (int i = 0; i < 200; i++) {
            group.add("region-" + i, world);
        }
        AdminGuiController admin = Phase7Fakes.adminController(
                Phase7Fakes.services(null, group, new Phase7Fakes.FakeDefaults(), null), List.of("a", "b"));
        Phase7Fakes.TestPlayer player = Phase7Fakes.TestPlayer.admin();
        PlayerGui gui = new PlayerGui(player.player(), GuiKind.ADMIN);
        gui.setView(AdminMenus.REGIONS);

        int runs = 200;
        long start = System.nanoTime();
        for (int i = 0; i < runs; i++) {
            AdminMenus.render(GuiTestSupport.MESSAGES, AdminMenus.REGIONS, 1 + (i % 5),
                    admin.snapshot(player.player(), gui));
        }
        double perRenderMs = (System.nanoTime() - start) / 1e6 / runs;
        System.out.printf("[perf] admin region list (200 regions) render: %.3f ms%n", perRenderMs);
        assertTrue(perRenderMs < 25, "render took " + perRenderMs + " ms");
    }
}
