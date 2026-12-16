package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingKey;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsViewTest {

    private final Messages messages = Messages.defaults();
    private final SettingsView hub = new SettingsView();
    private final SettingsCategoryView categoryView = new SettingsCategoryView();

    @Test
    void hubShowsOneCardPerCategory() {
        MenuPage page = hub.render(messages, request(SettingsData.of(PlayerSettings.defaults())));
        assertEquals(PageState.CONTENT, page.state());
        assertEquals("settings", page.id());
        assertEquals("main", page.parentId());

        long cards = page.slots().stream()
                .filter(slot -> slot.action() instanceof MenuAction.OpenSettingsCategory)
                .count();
        assertEquals(SettingsCategory.values().length, cards);
    }

    @Test
    void categoryPageListsEachSettingRow() {
        MenuPage page = categoryView.render(messages,
                request(SettingsData.of(PlayerSettings.defaults(), SettingsCategory.APPEARANCE)));
        assertEquals(PageState.CONTENT, page.state());
        assertEquals("settings-category", page.id());
        assertEquals("settings", page.parentId());

        var keys = SettingsCategory.APPEARANCE.keys();
        for (int i = 0; i < keys.size(); i++) {
            MenuSlot slot = page.slots().get(Slots.cardSlot(i));
            assertFalse(slot.item().name().isBlank(), "row " + i + " has a name");
            assertInstanceOf(MenuAction.NextSetting.class, slot.action());
            assertEquals(keys.get(i).name(), ((MenuAction.NextSetting) slot.action()).key());
        }
    }

    @Test
    void everySettingHasALabelValueAndExplanation() {
        PlayerSettings settings = PlayerSettings.defaults();
        for (SettingsCategory category : SettingsCategory.values()) {
            for (SettingKey key : category.keys()) {
                String label = SettingsFormat.label(messages, key);
                assertFalse(label.startsWith("gui."), "missing label for " + key);
                assertFalse(SettingsFormat.value(messages, settings, key).isBlank(),
                        "missing value for " + key);
                MenuItem row = SettingsFormat.row(messages, settings, key);
                assertTrue(row.lore().size() >= 2, "row explains itself and its click: " + key);
            }
        }
    }

    @Test
    void appearanceCategoryKeepsTheActionBarSetting() {
        MenuPage page = categoryView.render(messages,
                request(SettingsData.of(PlayerSettings.defaults(), SettingsCategory.APPEARANCE)));
        String names = page.slots().toString();
        assertFalse(names.contains("gui.settings.action-bar"),
                "the action bar row must resolve its messages.yml text");
        assertTrue(SettingsCategory.APPEARANCE.keys().contains(SettingKey.ACTION_BAR));
    }

    @Test
    void volumeRowShowsTheCurrentPercentage() {
        MenuPage page = categoryView.render(messages,
                request(SettingsData.of(PlayerSettings.defaults(), SettingsCategory.AUDIO)));
        String name = page.slots().get(Slots.cardSlot(0)).item().name();
        assertTrue(name.contains("100%"), name);
    }

    @Test
    void loadingAndErrorStatesKeepTheHeaderAndBack() {
        MenuPage loading = hub.render(messages, request(SettingsData.loadingState()));
        assertEquals(PageState.LOADING, loading.state());
        assertInstanceOf(MenuAction.Back.class, loading.actionAt(Slots.BACK));

        MenuPage error = hub.render(messages, request(SettingsData.error("boom")));
        assertEquals(PageState.ERROR, error.state());
        assertInstanceOf(MenuAction.Refresh.class, error.actionAt(Slots.PRIMARY));
    }

    private static ViewRequest request(SettingsData settings) {
        return new ViewRequest("settings", 1, 36, Set.of(), settings);
    }
}
