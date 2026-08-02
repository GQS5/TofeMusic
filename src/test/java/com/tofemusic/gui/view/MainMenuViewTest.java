package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.menu.TransportContext;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.PlaylistRepeat;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MainMenuViewTest {

    private final MainMenuView view = new MainMenuView();

    @Test
    void rendersBreadcrumbFromMessages() {
        Messages messages = Messages.defaults();
        ViewRequest request = requestWithPermissions();
        MenuPage page = view.render(messages, request);
        assertTrue(page.breadcrumb().contains("Main"));
    }

    @Test
    void noPrimaryCloseInHeader() {
        Messages messages = Messages.defaults();
        ViewRequest request = requestWithPermissions();
        MenuPage page = view.render(messages, request);
        assertNull(page.actionAt(Slots.PRIMARY),
                "the main menu has no verb, so the header primary stays empty");
    }

    @Test
    void noBackAtSlot27RootHasNoParent() {
        Messages messages = Messages.defaults();
        ViewRequest request = requestWithPermissions();
        MenuPage page = view.render(messages, request);
        assertNull(page.parentId());
        assertFalse(page.hasBack());
        MenuSlot backSlot = page.slots().get(Slots.BACK);
        assertNull(backSlot.action());
    }

    @Test
    void withAllPermissionsAllCardsAppear() {
        Messages messages = Messages.defaults();
        Set<String> perms = Set.of("tofemusic.play", "tofemusic.playlist");
        ViewRequest request = new ViewRequest("main", 1, null, 0L, 0xFF55FFFF, 24, perms);
        MenuPage page = view.render(messages, request);

        List<MenuSlot> slots = page.slots();
        assertTrue(hasContentWithName(slots, "Songs"));
        assertTrue(hasContentWithName(slots, "Favorites"));
        assertTrue(hasContentWithName(slots, "Playlists"));
        assertTrue(hasContentWithName(slots, "Statistics"));
        assertTrue(hasContentWithName(slots, "Settings"));
    }

    @Test
    void withoutPlayPermissionSongsCardOmitted() {
        Messages messages = Messages.defaults();
        Set<String> perms = Set.of("tofemusic.playlist");
        ViewRequest request = new ViewRequest("main", 1, null, 0L, 0xFF55FFFF, 24, perms);
        MenuPage page = view.render(messages, request);

        List<MenuSlot> slots = page.slots();
        assertFalse(hasContentWithName(slots, "Songs"), "Songs card should be omitted without play perm");
        assertTrue(hasContentWithName(slots, "Favorites"));
        assertTrue(hasContentWithName(slots, "Playlists"));
    }

    @Test
    void withoutPlaylistPermissionPlaylistsCardOmitted() {
        Messages messages = Messages.defaults();
        Set<String> perms = Set.of("tofemusic.play");
        ViewRequest request = new ViewRequest("main", 1, null, 0L, 0xFF55FFFF, 24, perms);
        MenuPage page = view.render(messages, request);

        List<MenuSlot> slots = page.slots();
        assertTrue(hasContentWithName(slots, "Songs"));
        assertFalse(hasContentWithName(slots, "Playlists"), "Playlists card should be omitted without playlist perm");
    }

    @Test
    void settingsCardAlwaysAppearsEvenWithNoPermissions() {
        Messages messages = Messages.defaults();
        ViewRequest request = new ViewRequest("main", 1, null, 0L, 0xFF55FFFF, 24, Set.of());
        MenuPage page = view.render(messages, request);
        assertTrue(hasContentWithName(page.slots(), "Settings"));
    }

    @Test
    void noCardCarriesComingSoonLoreAnymore() {
        Messages messages = Messages.defaults();
        Set<String> perms = Set.of("tofemusic.play", "tofemusic.playlist");
        ViewRequest request = new ViewRequest("main", 1, null, 0L, 0xFF55FFFF, 24, perms);
        MenuPage page = view.render(messages, request);

        List<MenuSlot> slots = page.slots();
        for (int i = Slots.CONTENT_FIRST; i <= Slots.CONTENT_LAST; i++) {
            MenuSlot slot = slots.get(i);
            if (slot.item().icon().key().equals("filler")) {
                continue;
            }
            assertFalse(slotHasLoreText(slot, "future"),
                    "Card [" + slot.item().name() + "] must not carry the coming-soon note");
            assertNotNull(page.actionAt(i), "Card [" + slot.item().name() + "] must be clickable");
        }
    }

    @Test
    void statisticsCardIsEnabledWithOpenStatsAction() {
        Messages messages = Messages.defaults();
        Set<String> perms = Set.of("tofemusic.play", "tofemusic.playlist");
        ViewRequest request = new ViewRequest("main", 1, null, 0L, 0xFF55FFFF, 24, perms);
        MenuPage page = view.render(messages, request);

        List<MenuSlot> slots = page.slots();
        for (int i = Slots.CONTENT_FIRST; i <= Slots.CONTENT_LAST; i++) {
            if (slots.get(i).item().name().contains("Statistics")) {
                MenuAction action = page.actionAt(i);
                assertNotNull(action, "Statistics card should have an action");
                assertInstanceOf(MenuAction.Open.class, action);
                assertEquals("stats", ((MenuAction.Open) action).viewId());
                assertFalse(slotHasLoreText(slots.get(i), "future"),
                        "Statistics is live and should not carry the coming-soon note");
            }
        }
    }

    @Test
    void allFiveDestinationCardsAreEnabled() {
        Messages messages = Messages.defaults();
        Set<String> perms = Set.of("tofemusic.play", "tofemusic.playlist");
        ViewRequest request = new ViewRequest("main", 1, null, 0L, 0xFF55FFFF, 24, perms);
        MenuPage page = view.render(messages, request);

        int enabledCount = 0;
        for (int i = Slots.CONTENT_FIRST; i <= Slots.CONTENT_LAST; i++) {
            MenuAction action = page.actionAt(i);
            if (action != null) {
                enabledCount++;
            }
        }
        assertEquals(5, enabledCount,
                "Songs, Favorites, Playlists, Statistics and Settings should all be clickable");
    }

    @Test
    void settingsCardHasOpenSettingsAction() {
        Messages messages = Messages.defaults();
        Set<String> perms = Set.of("tofemusic.play", "tofemusic.playlist");
        ViewRequest request = new ViewRequest("main", 1, null, 0L, 0xFF55FFFF, 24, perms);
        MenuPage page = view.render(messages, request);

        int settingsSlot = findSettingsSlot(page.slots());
        MenuAction action = page.actionAt(settingsSlot);
        assertNotNull(action, "settings card should have an action");
        assertInstanceOf(MenuAction.Open.class, action);
        assertEquals("settings", ((MenuAction.Open) action).viewId());
    }

    @Test
    void pageIsContentState() {
        Messages messages = Messages.defaults();
        ViewRequest request = requestWithPermissions();
        MenuPage page = view.render(messages, request);
        assertEquals(PageState.CONTENT, page.state());
    }

    @Test
    void contextStripHasOnlyTheHintsItem() {
        Messages messages = Messages.defaults();
        ViewRequest request = requestWithPermissions();
        MenuPage page = view.render(messages, request);

        List<MenuSlot> slots = page.slots();
        for (int i = Slots.CONTEXT_FIRST; i <= Slots.CONTEXT_LAST; i++) {
            MenuSlot slot = slots.get(i);
            assertNull(slot.action(), "context slot " + i + " carries no action");
            if (i == Slots.HINTS) {
                assertTrue(slot.item().name().contains("Hints"),
                        "the hints item lives at the start of the context row");
            } else {
                assertEquals("filler", slot.item().icon().key(),
                        "context slot " + i + " is filler by default");
            }
        }
    }

    @Test
    void headerBreadcrumbAtSlot30() {
        Messages messages = Messages.defaults();
        ViewRequest request = requestWithPermissions();
        MenuPage page = view.render(messages, request);

        MenuSlot headerSlot = page.slots().get(Slots.HEADER);
        assertNotNull(headerSlot.item());
        assertTrue(headerSlot.item().name().contains("Main"), "Header at slot 30 should show Main Menu");
        assertNull(headerSlot.action(), "Header is display-only, no action");
    }

    @Test
    void hintsAtSlot32() {
        Messages messages = Messages.defaults();
        ViewRequest request = requestWithPermissions();
        MenuPage page = view.render(messages, request);

        MenuSlot hintsSlot = page.slots().get(Slots.HINTS);
        assertNotNull(hintsSlot.item());
        assertTrue(hintsSlot.item().name().contains("Hints"), "Hints should be at slot 32");
        assertNull(hintsSlot.action(), "Hints are display-only");
    }

    @Test
    void closeActionLivesInThePlayerBar() {
        Messages messages = Messages.defaults();
        ViewRequest request = requestWithPermissions();
        MenuPage page = view.render(messages, request);

        MenuSlot closeSlot = page.slots().get(Slots.BAR_CLOSE);
        assertNotNull(closeSlot.action());
        assertInstanceOf(MenuAction.Close.class, closeSlot.action(),
                "Close lives in the player bar (slot 45) — equivalent to ESC, and never duplicated in the header");
    }

    @Test
    void disabledCardClickReturnsNullAction() {
        Messages messages = Messages.defaults();
        ViewRequest request = requestWithPermissions();
        MenuPage page = view.render(messages, request);

        for (int i = Slots.CONTENT_FIRST; i <= Slots.CONTENT_LAST; i++) {
            MenuSlot slot = page.slots().get(i);
            if (slot.item().name().contains("Statistics")) {
                assertNotNull(page.actionAt(i),
                        "Statistics card " + slot.item().name() + " at slot " + i + " must be clickable now");
                assertInstanceOf(MenuAction.Open.class, page.actionAt(i));
                assertEquals("stats", ((MenuAction.Open) page.actionAt(i)).viewId());
            }
        }
    }

    @Test
    void songsFavoritesPlaylistsAndSettingsCardsAreEnabledDestinations() {
        Messages messages = Messages.defaults();
        ViewRequest request = requestWithPermissions();
        MenuPage page = view.render(messages, request);

        int enabledCount = 0;
        for (int i = Slots.CONTENT_FIRST; i <= Slots.CONTENT_LAST; i++) {
            MenuAction action = page.actionAt(i);
            if (action != null) {
                enabledCount++;
            }
        }
        assertEquals(5, enabledCount,
                "Songs, Favorites, Playlists, Statistics and Settings should all be clickable");
    }

    @Test
    void songsCardHasOpenSongsAction() {
        Messages messages = Messages.defaults();
        ViewRequest request = requestWithPermissions();
        MenuPage page = view.render(messages, request);

        int songsSlot = findSlotNamed(page, "Songs");
        assertTrue(songsSlot >= 0, "Songs card should be present with the play permission");
        MenuAction action = page.actionAt(songsSlot);
        assertNotNull(action, "Songs card should have an action");
        assertInstanceOf(MenuAction.Open.class, action);
        assertEquals("songs", ((MenuAction.Open) action).viewId());
    }

    @Test
    void favoritesCardHasOpenFavoritesAction() {
        Messages messages = Messages.defaults();
        ViewRequest request = requestWithPermissions();
        MenuPage page = view.render(messages, request);

        int favoritesSlot = findSlotNamed(page, "Favorites");
        assertTrue(favoritesSlot >= 0, "Favorites card should be present");
        MenuAction action = page.actionAt(favoritesSlot);
        assertNotNull(action, "Favorites card should have an action");
        assertInstanceOf(MenuAction.OpenFavorites.class, action);
        assertFalse(slotHasLoreText(page.slots().get(favoritesSlot), "future"),
                "Favorites is live and should not carry the coming-soon note");
    }

    @Test
    void playlistsCardHasOpenPlaylistsAction() {
        Messages messages = Messages.defaults();
        ViewRequest request = requestWithPermissions();
        MenuPage page = view.render(messages, request);

        int playlistsSlot = findSlotNamed(page, "Playlists");
        assertTrue(playlistsSlot >= 0, "Playlists card should be present with the playlist permission");
        MenuAction action = page.actionAt(playlistsSlot);
        assertNotNull(action, "Playlists card should have an action");
        assertInstanceOf(MenuAction.OpenPlaylists.class, action);
        assertFalse(slotHasLoreText(page.slots().get(playlistsSlot), "future"),
                "Playlists is live and should not carry the coming-soon note");
    }

    @Test
    void barReflectsTheLiveTransportFromTheRequest() {
        TransportContext playing = new TransportContext(PlaybackState.PLAYING, "song-live",
                true, PlaylistRepeat.ALL, true, true, 65, 180);
        ViewRequest request = new ViewRequest("main", 1, null, 0L, 0xFF55FFFF, 24,
                Set.of("tofemusic.play", "tofemusic.playlist"),
                SongsData.empty(), PlaylistData.empty(), null, StatsData.empty(), SettingsData.empty(), playing);
        MenuPage page = view.render(Messages.defaults(), request);

        assertEquals("pause", page.slots().get(Slots.BAR_PLAY).item().icon().key(),
                "playing state shows the pause glyph");
        assertInstanceOf(MenuAction.PreviousTrack.class, page.actionAt(Slots.BAR_PREV),
                "active playlist wires previous track");
        assertInstanceOf(MenuAction.NextTrack.class, page.actionAt(Slots.BAR_NEXT));
        assertInstanceOf(MenuAction.FavoriteCurrent.class, page.actionAt(Slots.BAR_FAVORITE));
        assertTrue(page.slots().get(Slots.BAR_FAVORITE).item().name().contains("\u2665"),
                "favorite current song shows the filled heart");
        assertTrue(page.slots().get(Slots.BAR_STATUS).item().lore().stream().anyMatch(l -> l.contains("1:05")),
                "status shows the live position: " + page.slots().get(Slots.BAR_STATUS).item().lore());
    }

    private static ViewRequest requestWithPermissions() {
        return new ViewRequest("main", 1, null, 0L, 0xFF55FFFF, 24,
                Set.of("tofemusic.play", "tofemusic.playlist"));
    }

    private static boolean hasContentWithName(List<MenuSlot> slots, String name) {
        for (int i = Slots.CONTENT_FIRST; i <= Slots.CONTENT_LAST; i++) {
            if (slots.get(i).item().name().contains(name)) {
                return true;
            }
        }
        return false;
    }

    private static boolean slotHasLoreText(MenuSlot slot, String text) {
        return slot.item().lore().stream().anyMatch(l -> l.contains(text));
    }

    private static int findSettingsSlot(List<MenuSlot> slots) {
        for (int i = Slots.CONTENT_FIRST; i <= Slots.CONTENT_LAST; i++) {
            if (slots.get(i).item().name().contains("Settings")) {
                return i;
            }
        }
        return -1;
    }

    private static int findSlotNamed(MenuPage page, String name) {
        for (int i = Slots.CONTENT_FIRST; i <= Slots.CONTENT_LAST; i++) {
            if (page.slots().get(i).item().name().contains(name)) {
                return i;
            }
        }
        return -1;
    }
}
