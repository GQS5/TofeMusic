package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;

import java.util.ArrayList;
import java.util.List;

/**
 * The hub: one card per destination, laid out as a centred row. Cards are
 * filtered by permission, so the row re-centres itself instead of leaving
 * holes. Every card states what it opens, not just its name.
 */
public final class MainMenuView implements MenuView {

    private static final String ID = "main";
    private static final int COLUMNS = 4;

    private record Destination(String id, String nameKey, String loreKey, String hintKey,
                               String iconKey, String permission) {
    }

    private static final List<Destination> DESTINATIONS = List.of(
            new Destination("songs", "gui.main.songs", "gui.main.songs-lore", "gui.main.songs-hint",
                    IconRegistry.SONGS, "tofemusic.play"),
            new Destination("favorites", "gui.main.favorites", "gui.main.favorites-lore",
                    "gui.main.favorites-hint", IconRegistry.FAVORITES, null),
            new Destination("stats", "gui.main.statistics", "gui.main.statistics-lore",
                    "gui.main.statistics-hint", IconRegistry.STATISTICS, null),
            new Destination("settings", "gui.main.settings", "gui.main.settings-lore",
                    "gui.main.settings-hint", IconRegistry.SETTINGS, null));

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
                    List.of(messages.format(dest.loreKey()), messages.format(dest.hintKey())));
            builder.slot(Slots.cardSlot(slots.get(i)), item, actionFor(dest.id()));
        }
        return builder.build();
    }

    private static MenuAction actionFor(String id) {
        return switch (id) {
            case "songs" -> new MenuAction.Open("songs");
            case "favorites" -> new MenuAction.OpenFavorites();
            case "stats" -> new MenuAction.Open("stats");
            case "settings" -> new MenuAction.Open("settings");
            default -> null;
        };
    }
}
