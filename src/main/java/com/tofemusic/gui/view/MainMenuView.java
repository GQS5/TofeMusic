package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.messages.Messages;

import java.util.ArrayList;
import java.util.List;

/**
 * The hub: one card per destination, laid out as a centred grid. Cards are
 * filtered by permission, so the grid re-centres itself instead of leaving
 * holes.
 */
public final class MainMenuView implements MenuView {

    private static final String ID = "main";
    private static final int COLUMNS = 3;

    private record Destination(String id, String nameKey, String loreKey, String iconKey,
                               String permission) {
    }

    private static final List<Destination> DESTINATIONS = List.of(
            new Destination("songs", "gui.main.songs", "gui.main.songs.lore", IconRegistry.SONGS,
                    "tofemusic.play"),
            new Destination("favorites", "gui.main.favorites", "gui.main.favorites.lore",
                    IconRegistry.FAVORITE, null),
            new Destination("playlists", "gui.main.playlists", "gui.main.playlists.lore",
                    IconRegistry.PLAYLISTS, "tofemusic.playlist"),
            new Destination("search", "gui.main.search", "gui.main.search.lore", IconRegistry.SEARCH, null),
            new Destination("stats", "gui.main.statistics", "gui.main.statistics.lore",
                    IconRegistry.STATISTICS, null),
            new Destination("settings", "gui.main.settings", "gui.main.settings.lore",
                    IconRegistry.SETTINGS, null));

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String parentId() {
        return null;
    }

    @Override
    public MenuPage render(Messages messages, ViewRequest request) {
        String title = messages.format("gui.main.breadcrumb");
        MenuPage.Builder builder = MenuFrame.titled(messages, request, ID, null, title)
                .state(PageState.CONTENT);

        List<Destination> visible = new ArrayList<>();
        for (Destination dest : DESTINATIONS) {
            if (dest.permission() == null || request.playerPermissions().contains(dest.permission())) {
                visible.add(dest);
            }
        }
        List<Integer> slots = MenuFrame.centeredGrid(visible.size(), COLUMNS);
        for (int i = 0; i < visible.size(); i++) {
            Destination dest = visible.get(i);
            MenuItem item = new MenuItem(Icon.of(dest.iconKey()), messages.format(dest.nameKey()),
                    List.of(messages.format(dest.loreKey())));
            builder.slot(com.tofemusic.gui.menu.Slots.cardSlot(slots.get(i)), item, actionFor(dest.id()));
        }
        return builder.build();
    }

    private static MenuAction actionFor(String id) {
        return switch (id) {
            case "search" -> new MenuAction.Search();
            case "songs" -> new MenuAction.Open("songs");
            case "favorites" -> new MenuAction.OpenFavorites();
            case "playlists" -> new MenuAction.OpenPlaylists();
            case "stats" -> new MenuAction.Open("stats");
            case "settings" -> new MenuAction.Open("settings");
            default -> null;
        };
    }
}
