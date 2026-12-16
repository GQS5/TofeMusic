package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.settings.OverlayStyle;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingKey;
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
    private final SettingsView hub = new SettingsView();
    private final SettingsCategoryView categoryView = new SettingsCategoryView();

    @Test
    void hubParentIsMain() {
        assertEquals("main", hub.parentId());
        assertEquals("settings", hub.id());
        assertEquals("settings", categoryView.parentId());
    }

    @Test
    void hubBreadcrumbContainsSettings() {
        MenuPage page = hub.render(messages, hubRequest(PlayerSettings.defaults()));
        assertTrue(page.breadcrumb().contains("Settings"));
        assertTrue(page.slots().get(Slots.TITLE).item().name().contains("Settings"));
    }

    @Test
    void hubHasBackToMainAndNoPrimary() {
        MenuPage page = hub.render(messages, hubRequest(PlayerSettings.defaults()));
        MenuSlot backSlot = page.slots().get(Slots.BACK);
        assertNotNull(backSlot.item());
        assertInstanceOf(MenuAction.Back.class, backSlot.action());
        assertNull(page.actionAt(Slots.PRIMARY), "the hub has no header verb");
        assertInstanceOf(MenuAction.Close.class, page.actionAt(Slots.BAR_CLOSE));
    }

    @Test
    void hubShowsOneCardPerCategoryWithLiveSummaries() {
        PlayerSettings settings = new PlayerSettings(80, 1.25, RepeatMode.ALL, true, false,
                OverlayStyle.BOSSBAR, true, false, 18);
        MenuPage page = hub.render(messages, hubRequest(settings));

        int cards = 0;
        for (int i = Slots.CONTENT_FIRST; i <= Slots.CONTENT_LAST; i++) {
            MenuAction action = page.actionAt(i);
            if (action instanceof MenuAction.OpenSettingsCategory(String category)) {
                cards++;
                assertNotNull(SettingsCategory.byId(category), "known category: " + category);
            }
        }
        assertEquals(SettingsCategory.values().length, cards, "one card per category");

        String allLore = page.slots().stream()
                .flatMap(slot -> slot.item().lore().stream())
                .reduce("", (a, b) -> a + " " + b);
        assertTrue(allLore.contains("80%"), "hub summarizes the volume: " + allLore);
        assertTrue(allLore.contains("1.25x"), "hub summarizes the speed: " + allLore);
    }

    @Test
    void categoryPageRendersOnlyThatCategoryRows() {
        MenuPage page = categoryView.render(messages,
                categoryRequest(PlayerSettings.defaults(), SettingsCategory.PLAYBACK));

        List<SettingKey> expected = SettingsCategory.PLAYBACK.keys();
        for (int i = 0; i < expected.size(); i++) {
            MenuSlot slot = page.slots().get(Slots.cardSlot(i));
            MenuAction action = slot.action();
            assertInstanceOf(MenuAction.NextSetting.class, action);
            assertEquals(expected.get(i).name(), ((MenuAction.NextSetting) action).key());
        }
        assertNull(page.actionAt(Slots.cardSlot(expected.size())),
                "nothing else is rendered on the category page");
    }

    @Test
    void everyCategoryCoversItsSettingsExactlyOnce() {
        java.util.Set<SettingKey> seen = java.util.EnumSet.noneOf(SettingKey.class);
        for (SettingsCategory category : SettingsCategory.values()) {
            for (SettingKey key : category.keys()) {
                assertTrue(seen.add(key), key + " appears in more than one category");
            }
        }
        assertEquals(SettingsCategory.AUDIO.keys().size() + SettingsCategory.PLAYBACK.keys().size()
                        + SettingsCategory.APPEARANCE.keys().size() + SettingsCategory.ADVANCED.keys().size(),
                seen.size(), "every category key is unique");
    }

    @Test
    void categoryRowsShowCurrentValues() {
        PlayerSettings settings = new PlayerSettings(80, 1.25, RepeatMode.ALL, true, false,
                OverlayStyle.BOSSBAR, true, false, 18);
        MenuPage page = categoryView.render(messages,
                categoryRequest(settings, SettingsCategory.PLAYBACK));

        assertTrue(hasRow(page, "Playback speed"), "speed row present");
        assertTrue(hasRow(page, "1.25x"), "speed shows its value");
        assertTrue(hasRow(page, "Repeat"), "repeat row present");
        assertTrue(hasRow(page, "All"), "repeat shows its value");
        assertTrue(hasRow(page, "Shuffle"), "shuffle row present");
        assertTrue(hasRow(page, "On"), "shuffle shows On");
    }

    @Test
    void activeValuesAreHighlightedGold() {
        MenuPage page = categoryView.render(messages,
                categoryRequest(PlayerSettings.defaults(), SettingsCategory.APPEARANCE));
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
    void categoryBackReturnsToTheHub() {
        MenuPage page = categoryView.render(messages,
                categoryRequest(PlayerSettings.defaults(), SettingsCategory.AUDIO));
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));
        assertTrue(page.breadcrumb().contains("Audio"), "the category page names its category");
    }

    @Test
    void errorStateRendersWithRetry() {
        MenuPage hubError = hub.render(messages, new ViewRequest("settings", 1, null, 0L, 0xFF55FFFF, 36,
                Set.of(), SongsData.empty(), PlaylistData.empty(), null, StatsData.empty(),
                SettingsData.error("boom")));
        assertInstanceOf(MenuAction.Refresh.class, hubError.actionAt(Slots.PRIMARY));
        assertTrue(hubError.slots().get(Slots.centerSlot()).item().lore().stream()
                .anyMatch(l -> l.contains("boom")));

        MenuPage categoryError = categoryView.render(messages, new ViewRequest("settings-category", 1, null,
                0L, 0xFF55FFFF, 36, Set.of(), SongsData.empty(), PlaylistData.empty(), null,
                StatsData.empty(), SettingsData.error("boom")));
        assertInstanceOf(MenuAction.Refresh.class, categoryError.actionAt(Slots.PRIMARY));
    }

    @Test
    void loadingStateRenders() {
        MenuPage page = hub.render(messages, new ViewRequest("settings", 1, null, 0L, 0xFF55FFFF, 36,
                Set.of(), SongsData.empty(), PlaylistData.empty(), null, StatsData.empty(),
                SettingsData.loadingState()));
        assertNotNull(page);
        assertEquals(PageState.LOADING, page.state());
    }

    private static ViewRequest hubRequest(PlayerSettings settings) {
        return new ViewRequest("settings", 1, null, 0L, 0xFF55FFFF, 36, Set.of(),
                SongsData.empty(), PlaylistData.empty(), null, StatsData.empty(), SettingsData.of(settings));
    }

    private static ViewRequest categoryRequest(PlayerSettings settings, SettingsCategory category) {
        return new ViewRequest("settings-category", 1, null, 0L, 0xFF55FFFF, 36, Set.of(),
                SongsData.empty(), PlaylistData.empty(), null, StatsData.empty(),
                SettingsData.of(settings, category));
    }

    private static boolean hasRow(MenuPage page, String text) {
        for (int i = Slots.CONTENT_FIRST; i <= Slots.CONTENT_LAST; i++) {
            String name = page.slots().get(i).item().name();
            if (name != null && name.toLowerCase().contains(text.toLowerCase())) {
                return true;
            }
        }
        return false;
    }
}
