package com.tofemusic.gui;

import com.tofemusic.gui.admin.AdminMenus;
import com.tofemusic.gui.menu.AdminOp;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.modules.group.GroupPlaybackMode;
import com.tofemusic.modules.group.GroupRegionSelection;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Administrator GUI (spec 13): permissions, region inspection and control,
 * delete confirmation, playlist assignment, region creation through the
 * shared selection, and Default Music - every mutation through the Group
 * and Default Music services.
 */
class AdminGuiTest {

    private final Phase7Fakes.FakeGroup group = new Phase7Fakes.FakeGroup();
    private final Phase7Fakes.FakeDefaults defaults = new Phase7Fakes.FakeDefaults();
    private final GroupRegionSelection selection = new GroupRegionSelection(1_000_000);
    private final Phase7Fakes.SwitchableServices services =
            new Phase7Fakes.SwitchableServices(Phase7Fakes.services(null, group, defaults, selection));
    private final AdminGuiController admin = Phase7Fakes.adminController(services, List.of("chill", "boss"));
    private final Phase7Fakes.TestPlayer adminPlayer = Phase7Fakes.TestPlayer.admin();
    private final PlayerGui gui = new PlayerGui(adminPlayer.player(), GuiKind.ADMIN);

    private void at(String... path) {
        gui.stack().clear();
        for (String view : path) {
            gui.stack().push(view);
        }
        gui.setView(path[path.length - 1]);
        gui.setPage(1);
        admin.render(adminPlayer.player(), gui);
    }

    private void click(MenuAction action) {
        admin.handle(adminPlayer.player(), gui, action);
        gui.endAction();
    }

    private List<MenuAction> actionsOnScreen() {
        MenuPage page = AdminMenus.render(GuiTestSupport.MESSAGES, gui.view(), gui.page(),
                admin.snapshot(adminPlayer.player(), gui));
        List<MenuAction> actions = new ArrayList<>();
        for (int slot = 0; slot < 54; slot++) {
            if (page.actionAt(slot) != null) {
                actions.add(page.actionAt(slot));
            }
        }
        return actions;
    }

    // ------------------------------------------------------------------
    // Permissions
    // ------------------------------------------------------------------

    @Test
    void regularPlayersCannotOpenTheAdminMenu() {
        Phase7Fakes.TestPlayer regular = Phase7Fakes.TestPlayer.regular();
        assertFalse(AdminGuiController.mayOpen(regular.player()));

        Map<UUID, org.bukkit.entity.Player> online = new HashMap<>();
        GuiManager manager = new GuiManager(new GuiTestSupport.FakeMusicAPI(), new GuiTestSupport.FakePlaylistAPI(),
                GuiTestSupport.DIRECT, GuiTestSupport.MESSAGES, GuiTestSupport.SETTINGS, Logger.getLogger("t"),
                new GuiTestSupport.FakeFavoritesAPI(), new GuiTestSupport.FakeStatsAPI(),
                new GuiTestSupport.FakeSettingsAPI(), services, "BLAZE_ROD", online::get);

        assertTrue(manager.openAdmin(regular.player()));
        assertEquals(0, manager.openSessions(), "no admin session was created");
        assertEquals(0, regular.opened);
        assertTrue(regular.allMessages().contains("permission"), regular.allMessages());
    }

    @Test
    void theAdminMenuNeedsAGroupOrDefaultPermissionToo() {
        Phase7Fakes.TestPlayer onlyGui = new Phase7Fakes.TestPlayer(UUID.randomUUID(),
                Set.of(AdminGuiController.PERMISSION));
        assertFalse(AdminGuiController.mayOpen(onlyGui.player()));
    }

    @Test
    void anAdminWhoLosesPermissionIsClosedOnTheNextAction() {
        at(AdminMenus.HOME);
        adminPlayer.permissions.clear();

        click(new MenuAction.Open(AdminMenus.REGIONS));

        assertEquals(1, adminPlayer.closed);
        assertTrue(group.calls.isEmpty());
    }

    @Test
    void defaultOnlyAdminsCannotReachRegionScreens() {
        Phase7Fakes.TestPlayer defaultsOnly = new Phase7Fakes.TestPlayer(UUID.randomUUID(),
                Set.of(AdminGuiController.PERMISSION, AdminGuiController.DEFAULT_PERMISSION));
        PlayerGui session = new PlayerGui(defaultsOnly.player(), GuiKind.ADMIN);
        session.stack().push(AdminMenus.HOME);
        session.setView(AdminMenus.HOME);

        admin.handle(defaultsOnly.player(), session, new MenuAction.Open(AdminMenus.REGIONS));
        admin.handle(defaultsOnly.player(), session,
                new MenuAction.AdminRegionOp("x", AdminOp.START));

        assertEquals(AdminMenus.HOME, session.view());
        assertTrue(group.calls.isEmpty());
    }

    @Test
    void openingWithoutGroupModeExplainsInsteadOfOpening() {
        services.delegate = Phase7Fakes.services(new Phase7Fakes.FakeIndividual(), null, null, null);
        GuiManager manager = new GuiManager(new GuiTestSupport.FakeMusicAPI(), new GuiTestSupport.FakePlaylistAPI(),
                GuiTestSupport.DIRECT, GuiTestSupport.MESSAGES, GuiTestSupport.SETTINGS, Logger.getLogger("t"),
                new GuiTestSupport.FakeFavoritesAPI(), new GuiTestSupport.FakeStatsAPI(),
                new GuiTestSupport.FakeSettingsAPI(), services, "BLAZE_ROD", id -> null);

        assertTrue(manager.openAdmin(adminPlayer.player()));
        assertEquals(0, manager.openSessions());
        assertTrue(adminPlayer.allMessages().contains("Group mode"), adminPlayer.allMessages());
    }

    @Test
    void disablingTheGroupModuleClosesAnOpenAdminMenu() {
        Map<UUID, org.bukkit.entity.Player> online = new HashMap<>();
        online.put(adminPlayer.id, adminPlayer.player());
        GuiManager manager = new GuiManager(new GuiTestSupport.FakeMusicAPI(), new GuiTestSupport.FakePlaylistAPI(),
                GuiTestSupport.DIRECT, GuiTestSupport.MESSAGES, GuiTestSupport.SETTINGS, Logger.getLogger("t"),
                new GuiTestSupport.FakeFavoritesAPI(), new GuiTestSupport.FakeStatsAPI(),
                new GuiTestSupport.FakeSettingsAPI(), services, "BLAZE_ROD", online::get);
        gui.stack().push(AdminMenus.HOME);
        gui.setView(AdminMenus.HOME);
        manager.registerGui(adminPlayer.player(), gui);

        services.delegate = Phase7Fakes.services(null, null, null, null);
        manager.tickLiveGui();

        assertTrue(gui.isDisposed());
        assertEquals(1, adminPlayer.closed);
        assertEquals(0, manager.openSessions());
    }

    // ------------------------------------------------------------------
    // Regions
    // ------------------------------------------------------------------

    @Test
    void theRegionListShowsEveryRegion() {
        group.add("arena", adminPlayer.worldId);
        group.add("lobby", adminPlayer.worldId);
        at(AdminMenus.HOME, AdminMenus.REGIONS);

        List<MenuAction> actions = actionsOnScreen();
        assertTrue(actions.contains(new MenuAction.AdminOpenRegion("arena")), actions.toString());
        assertTrue(actions.contains(new MenuAction.AdminOpenRegion("lobby")), actions.toString());
    }

    @Test
    void inspectingARegionOffersItsControls() {
        group.add("arena", adminPlayer.worldId);
        at(AdminMenus.HOME, AdminMenus.REGIONS);
        click(new MenuAction.AdminOpenRegion("arena"));

        assertEquals(AdminMenus.REGION, gui.view());
        List<MenuAction> actions = actionsOnScreen();
        for (AdminOp op : List.of(AdminOp.START, AdminOp.STOP, AdminOp.NEXT, AdminOp.PREVIOUS,
                AdminOp.ASSIGN_PLAYLIST, AdminOp.CYCLE_MODE, AdminOp.CYCLE_REPEAT, AdminOp.TOGGLE_SILENT,
                AdminOp.DELETE)) {
            assertTrue(actions.contains(new MenuAction.AdminRegionOp("arena", op)), op + " in " + actions);
        }
    }

    @Test
    void regionTransportGoesThroughTheGroupService() {
        group.add("arena", adminPlayer.worldId);
        at(AdminMenus.HOME, AdminMenus.REGIONS, AdminMenus.REGION);
        gui.adminState().setRegion("arena");

        click(new MenuAction.AdminRegionOp("arena", AdminOp.START));
        click(new MenuAction.AdminRegionOp("arena", AdminOp.NEXT));
        click(new MenuAction.AdminRegionOp("arena", AdminOp.PREVIOUS));
        click(new MenuAction.AdminRegionOp("arena", AdminOp.STOP));

        assertEquals(List.of("start:arena", "next:arena", "previous:arena", "stop:arena"), group.calls);
    }

    @Test
    void regionSettingsCycleThroughTheGroupService() {
        group.add("arena", adminPlayer.worldId);
        at(AdminMenus.HOME, AdminMenus.REGIONS, AdminMenus.REGION);

        click(new MenuAction.AdminRegionOp("arena", AdminOp.CYCLE_MODE));
        click(new MenuAction.AdminRegionOp("arena", AdminOp.CYCLE_REPEAT));
        click(new MenuAction.AdminRegionOp("arena", AdminOp.TOGGLE_SILENT));

        assertEquals(GroupPlaybackMode.ON_ENTRY, group.regions.get("arena").mode());
        assertEquals(RepeatMode.ONE, group.regions.get("arena").repeat());
        assertTrue(group.regions.get("arena").silent());
    }

    @Test
    void deleteAsksForConfirmationFirst() {
        group.add("arena", adminPlayer.worldId);
        at(AdminMenus.HOME, AdminMenus.REGIONS, AdminMenus.REGION);

        click(new MenuAction.AdminRegionOp("arena", AdminOp.DELETE));

        assertEquals(AdminMenus.CONFIRM, gui.view());
        assertTrue(group.regions.containsKey("arena"), "nothing is deleted before confirmation");
        assertTrue(group.calls.isEmpty());
    }

    @Test
    void cancellingADeleteKeepsTheRegion() {
        group.add("arena", adminPlayer.worldId);
        at(AdminMenus.HOME, AdminMenus.REGIONS, AdminMenus.REGION);
        click(new MenuAction.AdminRegionOp("arena", AdminOp.DELETE));

        click(new MenuAction.AdminConfirm(false));

        assertEquals(AdminMenus.REGION, gui.view());
        assertTrue(group.regions.containsKey("arena"));
    }

    @Test
    void confirmingADeleteRemovesTheRegionAndReturnsToTheList() {
        group.add("arena", adminPlayer.worldId);
        at(AdminMenus.HOME, AdminMenus.REGIONS, AdminMenus.REGION);
        click(new MenuAction.AdminRegionOp("arena", AdminOp.DELETE));

        click(new MenuAction.AdminConfirm(true));

        assertEquals(List.of("delete:arena"), group.calls);
        assertEquals(AdminMenus.REGIONS, gui.view());
        assertTrue(adminPlayer.allMessages().contains("arena"), adminPlayer.allMessages());
    }

    @Test
    void assigningAPlaylistUsesThePicker() {
        group.add("arena", adminPlayer.worldId);
        at(AdminMenus.HOME, AdminMenus.REGIONS, AdminMenus.REGION);
        click(new MenuAction.AdminRegionOp("arena", AdminOp.ASSIGN_PLAYLIST));
        assertEquals(AdminMenus.PLAYLISTS, gui.view());
        assertTrue(actionsOnScreen().contains(new MenuAction.AdminPickPlaylist("boss")));
        assertFalse(actionsOnScreen().contains(new MenuAction.AdminPickPlaylist(null)),
                "a region cannot be left without a playlist from the picker");

        click(new MenuAction.AdminPickPlaylist("boss"));

        assertEquals("boss", group.regions.get("arena").playlist());
        assertEquals(AdminMenus.REGION, gui.view());
    }

    @Test
    void aRegionDeletedElsewhereReturnsToTheList() {
        at(AdminMenus.HOME, AdminMenus.REGIONS, AdminMenus.REGION);
        click(new MenuAction.AdminRegionOp("ghost", AdminOp.START));
        assertEquals(AdminMenus.REGIONS, gui.view());
        assertTrue(group.calls.isEmpty());
    }

    @Test
    void regionsAreCreatedFromTheSharedSelection() {
        at(AdminMenus.HOME, AdminMenus.CREATE);
        click(new MenuAction.AdminSelectionOp(AdminOp.CREATE));
        assertTrue(group.calls.isEmpty(), "no region without a ready selection");

        selection.setPos1(adminPlayer.id, adminPlayer.worldId, 0, 60, 0);
        selection.setPos2(adminPlayer.id, adminPlayer.worldId, 10, 70, 10);
        click(new MenuAction.AdminSelectionOp(AdminOp.CREATE));

        assertEquals(1, group.calls.size());
        assertTrue(group.calls.get(0).startsWith("create:disco-1"), group.calls.toString());
        assertEquals(AdminMenus.REGION, gui.view());
        assertEquals("disco-1", gui.adminState().region());
    }

    @Test
    void selectionButtonsSetCornersAtTheAdminsPosition() {
        at(AdminMenus.HOME, AdminMenus.CREATE);
        click(new MenuAction.AdminSelectionOp(AdminOp.SET_POS1));
        assertTrue(selection.hasPos1(adminPlayer.id));
        click(new MenuAction.AdminSelectionOp(AdminOp.CLEAR_SELECTION));
        assertFalse(selection.hasPos1(adminPlayer.id));
    }

    @Test
    void regionNamesSkipTakenOnes() {
        group.add("disco-1", adminPlayer.worldId);
        assertEquals("disco-2", AdminGuiController.nextRegionName(group.regions()));
    }

    // ------------------------------------------------------------------
    // Default music
    // ------------------------------------------------------------------

    @Test
    void theGlobalDefaultIsAssignedThroughTheDefaultService() {
        at(AdminMenus.HOME, AdminMenus.DEFAULT);
        click(new MenuAction.AdminChooseTarget(AdminMenus.GLOBAL_TARGET));
        assertEquals(AdminMenus.PLAYLISTS, gui.view());
        assertTrue(actionsOnScreen().contains(new MenuAction.AdminPickPlaylist(null)), "defaults can be cleared");

        click(new MenuAction.AdminPickPlaylist("chill"));

        assertEquals(List.of("global:chill"), defaults.calls);
        assertEquals(AdminMenus.DEFAULT, gui.view());
    }

    @Test
    void aWorldAssignmentCanBeSetAndCleared() {
        at(AdminMenus.HOME, AdminMenus.DEFAULT);
        click(new MenuAction.AdminChooseTarget(adminPlayer.worldId.toString()));
        click(new MenuAction.AdminPickPlaylist("boss"));
        click(new MenuAction.AdminChooseTarget(adminPlayer.worldId.toString()));
        click(new MenuAction.AdminPickPlaylist(null));

        assertEquals(List.of("world:" + adminPlayer.worldId + ":boss", "clear-world:" + adminPlayer.worldId),
                defaults.calls);
    }

    @Test
    void fadeAndRepeatAreAdjustedThroughTheDefaultService() {
        at(AdminMenus.HOME, AdminMenus.DEFAULT);
        long fade = defaults.config.fadeMillis();

        click(new MenuAction.AdminDefaultOp(AdminOp.FADE_UP));
        assertEquals(fade + AdminGuiController.FADE_STEP_MILLIS, defaults.config.fadeMillis());
        click(new MenuAction.AdminDefaultOp(AdminOp.FADE_DOWN));
        assertEquals(fade, defaults.config.fadeMillis());
        click(new MenuAction.AdminDefaultOp(AdminOp.DEFAULT_REPEAT));
        assertEquals(defaults.calls.get(2), "repeat:" + defaults.config.repeat());
    }

    @Test
    void theDefaultScreenShowsTheResolvedSource() {
        defaults.setGlobalPlaylist("chill");
        defaults.calls.clear();
        at(AdminMenus.HOME, AdminMenus.DEFAULT);
        String rendered = gui.currentPage().slots().toString();
        assertTrue(rendered.contains("chill"), rendered);
    }

    @Test
    void backWalksTheStackAndClosesAtTheRoot() {
        at(AdminMenus.HOME, AdminMenus.REGIONS);
        click(new MenuAction.Back());
        assertEquals(AdminMenus.HOME, gui.view());
        click(new MenuAction.Back());
        assertEquals(1, adminPlayer.closed);
    }
}
