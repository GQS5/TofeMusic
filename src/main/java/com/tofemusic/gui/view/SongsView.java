package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Paging;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.model.Song;
import com.tofemusic.messages.Messages;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * The library browser, reused for the Songs, Favorites and search-filtered
 * lists: up to {@link Slots#PAGE_SIZE} song rows, a left click plays and a
 * right click favorites. Metadata is provisioned lazily for the visible page
 * only by the controller.
 */
public final class SongsView implements MenuView {

    private static final String ID = "songs";
    private static final String PARENT_ID = "main";

    private static final int DISC_VARIANT_COUNT = 12;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String parentId() {
        return PARENT_ID;
    }

    @Override
    public MenuPage render(Messages messages, ViewRequest request) {
        SongsData songs = request.songs() == null ? SongsData.provisioning() : request.songs();
        String query = songs.searchQuery();
        if (songs.hasError()) {
            return errorPage(messages, request, songs.error(), query);
        }
        if (songs.isLoading()) {
            return loadingPage(messages, request, query, songs.favoritesOnly());
        }
        if (songs.names().isEmpty()) {
            return emptyPage(messages, request, query, songs.favoritesOnly());
        }
        return contentPage(messages, request, songs);
    }

    /**
     * Pure provisioning plan: given the library index and the requested page,
     * returns the names on the clamped page plus which of those still need
     * metadata loaded (the ones not already cached). Off-page songs are never
     * requested, keeping memory bounded by one page regardless of library size.
     */
    public static Provision planPage(List<String> library, int requestedPage, int pageSize,
                                     Function<String, Optional<Song>> cachedLookup) {
        Paging.PageSlice<String> slice = Paging.slice(library, requestedPage, pageSize);
        List<String> toLoad = new ArrayList<>();
        for (String name : slice.items()) {
            if (cachedLookup.apply(name).isEmpty()) {
                toLoad.add(name);
            }
        }
        return new Provision(slice.items(), List.copyOf(toLoad), slice.page(), slice.pages());
    }

    public record Provision(List<String> pageNames, List<String> toLoad, int page, int pages) {
    }

    private MenuPage contentPage(Messages messages, ViewRequest request, SongsData songs) {
        String query = songs.searchQuery();
        boolean searchMode = songs.isSearch();
        Paging.PageSlice<String> slice = Paging.slice(songs.names(), request.page(), request.pageSize());

        MenuPage.Builder builder = MenuFrame.titled(messages, request, ID, PARENT_ID,
                        breadcrumb(messages, query, songs.favoritesOnly()))
                .state(PageState.CONTENT)
                .back(MenuFrame.backItem(messages))
                .secondary(0, new MenuItem(Icon.of(IconRegistry.FAVORITE),
                                messages.format("gui.main.favorites"),
                                List.of(messages.format("gui.songs.favorites.shortcut.lore"))),
                        new MenuAction.OpenFavorites())
                .secondary(1, new MenuItem(Icon.of(IconRegistry.SHUFFLE),
                                messages.format("gui.songs.shuffle"),
                                List.of(messages.format("gui.songs.shuffle.lore"))),
                        new MenuAction.Shuffle());

        MenuItem search = searchMode
                ? new MenuItem(Icon.of(IconRegistry.CLEAR), messages.format("gui.songs.clear-search"),
                        List.of(messages.format("gui.songs.clear-search.lore")))
                : new MenuItem(Icon.of(IconRegistry.SEARCH), messages.format("gui.songs.search"),
                        List.of(messages.format("gui.songs.search.lore")));
        builder.primary(search, searchMode ? new MenuAction.ClearSearch() : new MenuAction.Search());

        MenuFrame.paging(builder, messages, slice.page(), slice.pages());
        for (int i = 0; i < slice.items().size(); i++) {
            String name = slice.items().get(i);
            Song song = songs.metadata().get(name);
            builder.slot(Slots.cardSlot(i),
                    songRow(messages, name, song, name.equals(songs.currentSongId()), songs.isFavorite(name)),
                    new MenuAction.PlaySong(name));
        }
        return builder.build();
    }

    static MenuItem songRow(Messages messages, String name, Song song, boolean playing, boolean favorite) {
        List<String> lore = new ArrayList<>();
        String displayName = name;
        if (favorite) {
            displayName = messages.format("gui.songs.row.favorite-marker") + " " + displayName;
        }
        if (playing) {
            displayName = messages.format("gui.songs.row.playing-marker") + " " + displayName;
        }
        if (song != null) {
            lore.add(messages.format("gui.songs.row.artist", "value", song.metadata().author()));
            lore.add(messages.format("gui.songs.row.meta", "value", formatDuration(song.durationSeconds()),
                    "notes", String.valueOf(song.noteCount())));
            lore.add(messages.format("gui.songs.row.details", "tempo",
                    String.valueOf(Math.round(song.metadata().tempoTicksPerSecond())),
                    "layers", String.valueOf(song.layers().size()),
                    "format", String.valueOf(song.metadata().formatVersion())));
        } else {
            lore.add(messages.format("gui.songs.row.no-metadata"));
        }
        lore.add(messages.format("gui.songs.row.play-hint"));
        Icon icon = playing ? Icon.glowing(iconKeyFor(name)) : Icon.of(iconKeyFor(name));
        return new MenuItem(icon, displayName, lore);
    }

    private MenuPage loadingPage(Messages messages, ViewRequest request, String query, boolean favoritesOnly) {
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.LOADING,
                breadcrumb(messages, query, favoritesOnly),
                MenuFrame.loadingCard(messages, "gui.songs.loading.lore"),
                MenuFrame.backItem(messages), new MenuAction.Back(), null, null);
    }

    private MenuPage emptyPage(Messages messages, ViewRequest request, String query, boolean favoritesOnly) {
        boolean searchMode = query != null && !query.isBlank();
        String title;
        String lore;
        if (searchMode) {
            title = messages.format("gui.songs.search.empty", "query", query);
            lore = messages.format("gui.songs.search.empty.lore");
        } else if (favoritesOnly) {
            title = messages.format("gui.songs.favorites.empty");
            lore = messages.format("gui.songs.favorites.empty.lore");
        } else {
            title = messages.format("gui.songs.empty");
            lore = messages.format("gui.songs.empty.lore");
        }
        MenuItem illustration = new MenuItem(Icon.of(IconRegistry.INFO), title, List.of(lore));
        MenuItem refine = searchMode
                ? MenuItem.of(Icon.of(IconRegistry.SEARCH), messages.format("gui.search.results.refine"))
                : null;
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.EMPTY,
                breadcrumb(messages, query, favoritesOnly), illustration,
                MenuFrame.backItem(messages), new MenuAction.Back(), refine, new MenuAction.Search());
    }

    private MenuPage errorPage(Messages messages, ViewRequest request, String reason, String query) {
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.ERROR,
                breadcrumb(messages, query, false),
                MenuFrame.errorCard(messages, "gui.songs.error", reason),
                MenuFrame.backItem(messages), new MenuAction.Back(),
                MenuFrame.retryItem(messages), new MenuAction.Refresh());
    }

    private static String breadcrumb(Messages messages, String query, boolean favoritesOnly) {
        if (query != null && !query.isBlank()) {
            return messages.format("gui.songs.search.breadcrumb", "query", query);
        }
        if (favoritesOnly) {
            return messages.format("gui.songs.favorites.breadcrumb");
        }
        return messages.format("gui.songs.breadcrumb");
    }

    /**
     * Deterministic, stable music-disc icon key derived from the song id, so
     * each song keeps a recognizable icon across sessions. {@code String}
     * hashing is specified by the JDK and stable across runs and JVMs.
     */
    public static String iconKeyFor(String name) {
        int hash = (name == null ? 0 : name.hashCode()) & 0x7FFFFFFF;
        return "disc-" + (hash % DISC_VARIANT_COUNT);
    }

    /** Formats seconds as {@code m:ss}. */
    public static String formatDuration(double seconds) {
        long total = Math.round(seconds);
        long minutes = total / 60;
        long secs = total % 60;
        return minutes + ":" + (secs < 10 ? "0" + secs : String.valueOf(secs));
    }
}
