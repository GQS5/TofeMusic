package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.settings.OverlayStyle;
import com.tofemusic.settings.PlayerSettings;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsViewTest {

    private final Messages messages = Messages.defaults();
    private final SettingsView view = new SettingsView();

    @Test
    void parentIsMain() {
        assertEquals("main", view.parentId());
    }

    @Test
    void breadcrumbContainsSettings() {
        MenuPage page = view.render(messages, settingsRequest(PlayerSettings.defaults()));
        assertTrue(page.breadcrumb().contains("Settings"));
    }

    @Test
    void hasBackAtSlot27WithBackAction() {
        MenuPage page = view.render(messages, settingsRequest(PlayerSettings.defaults()));
        MenuSlot backSlot = page.slots().get(Slots.BACK);
        assertNotNull(backSlot.item());
        assertInstanceOf(MenuAction.Back.class, backSlot.action());
    }

    @Test
    void noDuplicateCloseInHeader() {
        MenuPage page = view.render(messages, settingsRequest(PlayerSettings.defaults()));
        assertNull(page.actionAt(Slots.PRIMARY),
                "settings has no header verb; Close lives only in the player bar");
        assertInstanceOf(MenuAction.Close.class, page.actionAt(Slots.BAR_CLOSE));
    }

    @Test
    void accentComesFromTheSharedRequest() {
        MenuPage page = view.render(messages, settingsRequest(PlayerSettings.defaults()));
        assertEquals(0xFF55FFFF, page.accent());
    }

    @Test
    void everySettingRowCarriesNextSettingAction() {
        MenuPage page = view.render(messages, settingsRequest(PlayerSettings.defaults()));
        int actionCount = 0;
        for (int i = 0; i < Slots.PAGE_SIZE; i++) {
            MenuAction action = page.actionAt(Slots.cardSlot(i));
            if (action instanceof MenuAction.NextSetting(String key)) {
                actionCount++;
                assertTrue(key.matches("VOLUME|SPEED|REPEAT|SHUFFLE|OVERLAY_ENABLED|OVERLAY_STYLE|"
                        + "AUTO_RESUME|ACTION_BAR|AUTO_PLAY_NEXT|PAGE_SIZE"), "known setting key: " + key);
            }
        }
        assertEquals(7, actionCount, "the first settings page shows seven interactive rows");
    }

    @Test
    void sectionHeadersHaveNoAction() {
        MenuPage page = view.render(messages, settingsRequest(PlayerSettings.defaults()));
        int headers = 0;
        Set<String> icons = Set.of("audio", "playback", "appearance", "accessibility", "notifications",
                "advanced", "developer");
        for (int i = 0; i < Slots.PAGE_SIZE; i++) {
            MenuSlot slot = page.slots().get(Slots.cardSlot(i));
            if (icons.contains(slot.item().icon().key())) {
                assertNull(slot.action(), "section headers are informational");
                headers++;
            }
        }
        assertEquals(5, headers, "the first settings page shows five section headers");
    }

    @Test
    void rowsShowCurrentValues() {
        PlayerSettings settings = new PlayerSettings(80, 1.25, RepeatMode.ALL, true, false,
                OverlayStyle.BOSSBAR, true, false, 36);
        MenuPage page = view.render(messages, settingsRequest(settings));

        List<MenuSlot> slots = page.slots();
        assertTrue(hasRow(slots, "Volume"), "volume row present");
        assertTrue(hasRow(slots, "80%"), "volume shows its value");
        assertTrue(hasRow(slots, "Playback speed"), "speed row present");
        assertTrue(hasRow(slots, "1.25x"), "speed shows its value");
        assertTrue(hasRow(slots, "Repeat"), "repeat row present");
        assertTrue(hasRow(slots, "All"), "repeat shows its value");
        assertTrue(hasRow(slots, "Shuffle"), "shuffle row present");
        assertTrue(hasRow(slots, "On"), "shuffle shows On");
        assertTrue(hasRow(slots, "Overlay"), "overlay row present");
        assertTrue(hasRow(slots, "BossBar"), "overlay style shows its value");
        assertTrue(hasRow(slots, "Auto resume"), "auto-resume row present");
    }

    @Test
    void secondPageShowsTailSettings() {
        PlayerSettings settings = PlayerSettings.defaults();
        MenuPage page = view.render(messages, settingsRequest(settings, 2, null));
        MenuAction.NextSetting actionBar = (MenuAction.NextSetting) page.actionAt(Slots.cardSlot(0));
        MenuAction.NextSetting autoPlayNext = (MenuAction.NextSetting) page.actionAt(Slots.cardSlot(2));
        MenuAction.NextSetting pageSize = (MenuAction.NextSetting) page.actionAt(Slots.cardSlot(4));
        assertEquals("ACTION_BAR", actionBar.key());
        assertEquals("AUTO_PLAY_NEXT", autoPlayNext.key());
        assertEquals("PAGE_SIZE", pageSize.key());
        assertEquals(2, page.pages(), "settings should span two pages now");
    }

    @Test
    void defaultValueRendering() {
        MenuPage page = view.render(messages, settingsRequest(PlayerSettings.defaults()));
        List<MenuSlot> slots = page.slots();
        assertTrue(hasRow(slots, "100%"), "default volume is 100%");
        assertTrue(hasRow(slots, "1.0x"), "default speed is 1.0x");
        assertTrue(hasRow(slots, "Off"), "default repeat is Off");
        assertTrue(hasRow(slots, "BossBar"), "default overlay style is BossBar");
    }

    @Test
    void errorStateRendersWithRetry() {
        ViewRequest request = settingsRequest(PlayerSettings.defaults());
        MenuPage page = view.render(messages, settingsRequest(PlayerSettings.defaults(), 1, "boom"));
        MenuSlot primary = page.slots().get(Slots.PRIMARY);
        assertInstanceOf(MenuAction.Refresh.class, primary.action());
    }

    @Test
    void activeValuesAreHighlightedGold() {
        MenuPage page = view.render(messages, settingsRequest(PlayerSettings.defaults()));
        boolean anyHighlighted = false;
        for (int i = Slots.CONTENT_FIRST; i <= Slots.CONTENT_LAST; i++) {
            MenuSlot slot = page.slots().get(i);
            if (slot.action() instanceof MenuAction.NextSetting) {
                assertTrue(slot.item().name().contains("\u00A7e"),
                        "active value is highlighted gold: " + slot.item().name());
                anyHighlighted = true;
            }
        }
        assertTrue(anyHighlighted, "at least one setting row carries a highlighted value");
    }

    @Test
    void loadingStateRenders() {
        SettingsData data = SettingsData.loadingState();
        MenuPage page = view.render(messages, new ViewRequest("settings", 1, null, 0L, 0xFF55FFFF, 24,
                Set.of(), SongsData.empty(), PlaylistData.empty(), null, StatsData.empty(), data));
        assertNotNull(page);
    }

    private static ViewRequest settingsRequest(PlayerSettings settings) {
        return settingsRequest(settings, 1, null);
    }

    private static ViewRequest settingsRequest(PlayerSettings settings, int page, String error) {
        SettingsData data = error == null
                ? SettingsData.of(settings)
                : SettingsData.error(error);
        return new ViewRequest("settings", page, null, 0L, 0xFF55FFFF, 24, Set.of(),
                SongsData.empty(), PlaylistData.empty(), null, StatsData.empty(), data);
    }

    private static boolean hasRow(List<MenuSlot> slots, String text) {
        for (int i = Slots.CONTENT_FIRST; i <= Slots.CONTENT_LAST; i++) {
            String name = slots.get(i).item().name();
            if (name != null && name.toLowerCase().contains(text.toLowerCase())) {
                return true;
            }
        }
        return false;
    }
}
