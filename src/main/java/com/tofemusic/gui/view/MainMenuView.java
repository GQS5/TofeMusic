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

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class MainMenuView implements MenuView {

    private static final String ID = "main";

    private static final class Destination {
        final String id;
        final String nameKey;
        final String loreKey;
        final String iconKey;
        final String permission;

        Destination(String id, String nameKey, String loreKey, String iconKey, String permission) {
            this.id = id;
            this.nameKey = nameKey;
            this.loreKey = loreKey;
            this.iconKey = iconKey;
            this.permission = permission;
        }
    }

    private static final List<Destination> DESTINATIONS = List.of(
            new Destination("songs", "gui.main.songs", "gui.main.songs.lore", "songs", "tofemusic.play"),
            new Destination("favorites", "gui.main.favorites", "gui.main.favorites.lore", "favorites", null),
            new Destination("playlists", "gui.main.playlists", "gui.main.playlists.lore", "playlists", "tofemusic.playlist"),
            new Destination("statistics", "gui.main.statistics", "gui.main.statistics.lore", "statistics", null),
            new Destination("settings", "gui.main.settings", "gui.main.settings.lore", "settings", null)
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
        List<MenuItem> content = new ArrayList<>();
        List<EnabledSlot> enabled = new ArrayList<>();
        for (Destination dest : DESTINATIONS) {
            if (dest.permission != null && !request.playerPermissions().contains(dest.permission)) {
                continue;
            }
            String name = messages.format(dest.nameKey);
            MenuAction action = actionFor(dest.id);
            boolean navigable = action != null;
            List<String> lore = navigable
                    ? List.of(messages.format(dest.loreKey))
                    : List.of(messages.format(dest.loreKey), messages.format("gui.main.coming-soon"));
            int slot = content.size();
            content.add(new MenuItem(Icon.of(dest.iconKey), name, lore));
            if (action != null) {
                enabled.add(new EnabledSlot(slot, content.get(slot), action));
            }
        }

        MenuItem brand = new MenuItem(Icon.of(IconRegistry.NOW_PLAYING), messages.format("gui.main.brand"),
                List.of(messages.format("gui.main.brand.lore"), messages.format("gui.main.hero.lore")));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), messages.format("gui.main.breadcrumb"));
        MenuItem search = new MenuItem(Icon.of(IconRegistry.SEARCH), messages.format("gui.main.search"),
                List.of(messages.format("gui.main.search.lore")));
        MenuItem nowPlaying = new MenuItem(Icon.of(IconRegistry.NOW_PLAYING), messages.format("gui.main.now-playing"),
                List.of(messages.format("gui.main.now-playing.lore")));
        MenuItem shuffle = new MenuItem(Icon.of(IconRegistry.SHUFFLE), messages.format("gui.main.shuffle"),
                List.of(messages.format("gui.main.shuffle.lore")));

        MenuPage.Builder builder = new MenuPage.Builder(ID, null)
                .breadcrumb(messages.format("gui.main.breadcrumb"))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .slot(Slots.BACK, brand)
                .header(header)
                .headerContext(0, search, new MenuAction.Search())
                .headerContext(1, nowPlaying, new MenuAction.Open("now-playing"))
                .headerContext(2, shuffle, new MenuAction.Shuffle())
                .state(PageState.CONTENT);
        for (EnabledSlot entry : enabled) {
            int slot = Slots.cardSlot(entry.slot());
            builder.slot(slot, entry.item(), entry.action());
        }
        return builder.build();
    }

    /** The navigation action for a destination id (null when still coming soon). */
    private static MenuAction actionFor(String id) {
        return switch (id) {
            case "songs" -> new MenuAction.Open("songs");
            case "favorites" -> new MenuAction.OpenFavorites();
            case "playlists" -> new MenuAction.OpenPlaylists();
            case "statistics" -> new MenuAction.Open("stats");
            case "settings" -> new MenuAction.Open("settings");
            default -> null;
        };
    }

    private record EnabledSlot(int slot, MenuItem item, MenuAction action) {
    }
}
