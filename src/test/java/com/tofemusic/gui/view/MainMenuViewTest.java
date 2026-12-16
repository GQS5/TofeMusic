package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MainMenuViewTest {

    private static final Set<String> ALL_PERMISSIONS = Set.of("tofemusic.play", "tofemusic.playlist");

    private final MainMenuView view = new MainMenuView();
    private final Messages messages = Messages.defaults();

    private MenuPage render(Set<String> permissions) {
        return view.render(messages, new ViewRequest("main", 1, 36, permissions));
    }

    @Test
    void hubShowsItsFourDestinationsInOneCentredRow() {
        MenuPage page = render(ALL_PERMISSIONS);
        assertEquals("main", page.id());
        assertNull(page.parentId(), "the hub is the root");
        assertNull(page.actionAt(Slots.BACK), "the hub is the root: no back button");

        List<Integer> occupied = page.slots().stream()
                .filter(slot -> slot.slot() < Slots.BAR_FIRST)
                .filter(slot -> slot.action() != null)
                .map(MenuSlot::slot)
                .toList();
        assertEquals(List.of(20, 21, 22, 23), occupied, "four cards centred in the content grid");
    }

    @Test
    void songsCardRespectsThePlayPermission() {
        assertTrue(render(ALL_PERMISSIONS).slots().stream()
                        .anyMatch(slot -> slot.action() instanceof MenuAction.Open open
                                && "songs".equals(open.viewId())),
                "permitted players can open the library");
        assertFalse(render(Set.of()).slots().stream()
                        .anyMatch(slot -> slot.action() instanceof MenuAction.Open open
                                && "songs".equals(open.viewId())),
                "without tofemusic.play the library card is hidden");
    }

    @Test
    void favoritesCardOpensTheSongsFavoritesMode() {
        MenuPage page = render(ALL_PERMISSIONS);
        assertTrue(page.slots().stream()
                .anyMatch(slot -> slot.action() instanceof MenuAction.OpenFavorites));
    }

    @Test
    void statisticsAndSettingsOpenTheirViews() {
        MenuPage page = render(ALL_PERMISSIONS);
        assertTrue(page.slots().stream()
                .anyMatch(slot -> slot.action() instanceof MenuAction.Open open
                        && "stats".equals(open.viewId())));
        assertTrue(page.slots().stream()
                .anyMatch(slot -> slot.action() instanceof MenuAction.Open open
                        && "settings".equals(open.viewId())));
    }

    @Test
    void everyCardExplainsWhatItOpens() {
        MenuPage page = render(ALL_PERMISSIONS);
        int cards = 0;
        for (MenuSlot slot : page.slots()) {
            if (slot.slot() >= Slots.BAR_FIRST || slot.action() == null) {
                continue;
            }
            cards++;
            assertFalse(slot.item().name().isBlank(), "card has a name");
            assertTrue(slot.item().lore().size() >= 2,
                    "card explains itself and its click: " + slot.item().lore());
        }
        assertEquals(4, cards);
    }

    @Test
    void hubCarriesTheFourControlBar() {
        MenuPage page = render(ALL_PERMISSIONS);
        assertInstanceOf(MenuAction.Repeat.class, page.actionAt(Slots.BAR_REPEAT));
        assertInstanceOf(MenuAction.Open.class, page.actionAt(Slots.BAR_NOW_PLAYING));
        assertNull(page.actionAt(Slots.BAR_PREV));
        assertNull(page.actionAt(Slots.BAR_NEXT));
    }

    @Test
    void renderedTextHasNoRawFormattingCodes() {
        MenuPage page = render(ALL_PERMISSIONS);
        for (MenuSlot slot : page.slots()) {
            assertClean(slot.item().name());
            for (String line : slot.item().lore()) {
                assertClean(line);
            }
        }
    }

    private static void assertClean(String text) {
        assertFalse(text.contains("&"), "raw legacy code in: " + text);
        assertFalse(text.contains("<"), "raw MiniMessage tag in: " + text);
    }
}
