package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.menu.TransportBar;
import com.tofemusic.messages.Messages;

import java.util.List;
import java.util.Set;

public final class MainMenuView implements MenuView {

    private static final String ID = "main";

    private record Destination(int slot, String id, String nameKey, String loreKey, String iconKey,
                               String permission) {
    }

    private static final List<Destination> DESTINATIONS = List.of(
            new Destination(0, "songs", "gui.main.songs", "gui.main.songs.lore", IconRegistry.SONGS, "tofemusic.play"),
            new Destination(1, "favorites", "gui.main.favorites", "gui.main.favorites.lore", IconRegistry.FAVORITE, null),
            new Destination(2, "playlists", "gui.main.playlists", "gui.main.playlists.lore", IconRegistry.PLAYLISTS, "tofemusic.playlist"),
            new Destination(3, "stats", "gui.main.statistics", "gui.main.statistics.lore", IconRegistry.STATISTICS, null),
            new Destination(4, "settings", "gui.main.settings", "gui.main.settings.lore", IconRegistry.SETTINGS, null),
            new Destination(5, "search", "gui.main.search", "gui.main.search.lore", IconRegistry.SEARCH, null)
    );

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
        MenuPage.Builder builder = new MenuPage.Builder(ID, null)
                .breadcrumb(messages.format("gui.main.breadcrumb"))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .state(PageState.CONTENT);

        for (Destination dest : DESTINATIONS) {
            if (dest.permission != null && !request.playerPermissions().contains(dest.permission)) {
                continue;
            }

            List<String> lore = List.of(messages.format(dest.loreKey));
            MenuItem item = new MenuItem(Icon.of(dest.iconKey), messages.format(dest.nameKey), lore);
            builder.slot(Slots.cardSlot(dest.slot), item, actionFor(dest.id));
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
