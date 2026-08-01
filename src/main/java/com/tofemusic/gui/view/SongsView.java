package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Paging;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.model.Song;
import com.tofemusic.messages.Messages;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

/**
 * The Songs menu: browse the library (24 songs per page), play a song with a
 * left click, favorite a song with a right click, and show lazy metadata for
 * the visible page only.
 *
 * <p>The view is a pure render function over {@link SongsData}; async
 * provisioning (loading metadata for the current page) lives in the GUI
 * controller, which feeds the resulting snapshot back to this view.
 */
public final class SongsView implements MenuView {

    private static final String ID = "songs";
    private static final String PARENT_ID = "main";
    private static final int ACCENT = 0xFF5555FF;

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
        List<MenuItem> rows = new ArrayList<>();
        for (String name : slice.items()) {
            Song song = songs.metadata().get(name);
            rows.add(songRow(messages, name, song, name.equals(songs.currentSongId()), songs.isFavorite(name)));
        }

        MenuItem back = new MenuItem(Icon.of("back"), messages.format("gui.nav.back"),
                List.of(messages.format("gui.nav.back.lore")));
        MenuItem header = MenuItem.of(Icon.of("header"), breadcrumb(messages, query, songs.favoritesOnly()));
        MenuItem close = new MenuItem(Icon.of("close"), messages.format("gui.nav.close"),
                List.of(messages.format("gui.nav.close.lore")));
        MenuItem repeat = new MenuItem(Icon.of("repeat"),
                messages.format("gui.songs.repeat", "mode", highlight(messages, repeatName(messages, songs.repeat()))),
                List.of(messages.format("gui.songs.repeat.lore")));
        MenuItem shuffle = new MenuItem(Icon.of("shuffle"), messages.format("gui.songs.shuffle"),
                List.of(messages.format("gui.songs.shuffle.lore")));
        MenuItem search = searchMode
                ? new MenuItem(Icon.of("clear"), messages.format("gui.songs.clear-search"),
                        List.of(messages.format("gui.songs.clear-search.lore")))
                : new MenuItem(Icon.of("search"), messages.format("gui.songs.search"),
                        List.of(messages.format("gui.songs.search.lore")));
        MenuItem prev = MenuItem.of(Icon.of("prev"), messages.format("gui.nav.prev-page"));
        MenuItem indicator = MenuItem.of(Icon.of("page"),
                messages.format("gui.nav.page", "page", String.valueOf(slice.page()),
                        "pages", String.valueOf(slice.pages())));
        MenuItem next = MenuItem.of(Icon.of("next"), messages.format("gui.nav.next-page"));

        MenuPage.Builder builder = new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.CONTENT)
                .breadcrumb(breadcrumb(messages, query, songs.favoritesOnly()))
                .accent(ACCENT)
                .page(slice.page())
                .pages(slice.pages())
                .content(rows)
                .context(0, repeat, new MenuAction.Repeat())
                .context(1, shuffle, new MenuAction.Shuffle())
                .context(2, search, searchMode ? new MenuAction.ClearSearch() : new MenuAction.Search())
                .slot(Slots.BACK, back, searchMode ? new MenuAction.ClearSearch() : new MenuAction.Back())
                .paging(prev, indicator, next)
                .header(header)
                .primary(close, new MenuAction.Close());
        for (int i = 0; i < slice.items().size(); i++) {
            int slot = Slots.CONTENT_FIRST + i;
            builder.slot(slot, rows.get(i), new MenuAction.PlaySong(slice.items().get(i)));
        }
        return builder.build();
    }

    private static MenuItem songRow(Messages messages, String name, Song song, boolean playing, boolean favorite) {
        List<String> lore = new ArrayList<>();
        String displayName = name;
        if (favorite) {
            displayName = messages.format("gui.songs.row.favorite-marker") + " " + displayName;
        }
        if (playing) {
            displayName = messages.format("gui.songs.row.playing-marker") + " " + displayName;
            lore.add(messages.format("gui.songs.row.playing"));
        }
        if (song != null) {
            lore.add(messages.format("gui.songs.row.duration", "value", formatDuration(song.durationSeconds())));
            lore.add(messages.format("gui.songs.row.notes", "value", String.valueOf(song.noteCount())));
            if (song.metadata().author() != null && !song.metadata().author().isBlank()) {
                lore.add(messages.format("gui.songs.row.author", "value", song.metadata().author()));
            }
        }
        lore.add(favorite
                ? messages.format("gui.songs.row.favorite")
                : messages.format("gui.songs.row.not-favorite"));
        lore.add(messages.format("gui.songs.row.play-hint"));
        Icon icon = playing ? Icon.glowing(iconKeyFor(name)) : Icon.of(iconKeyFor(name));
        return new MenuItem(icon, displayName, lore);
    }

    private MenuPage loadingPage(Messages messages, ViewRequest request, String query, boolean favoritesOnly) {
        MenuItem header = MenuItem.of(Icon.of("header"), breadcrumb(messages, query, favoritesOnly));
        MenuItem loading = MenuItem.of(Icon.of("note"), messages.format("gui.loading"));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.LOADING)
                .breadcrumb(breadcrumb(messages, query, favoritesOnly))
                .accent(ACCENT)
                .content(List.of(loading))
                .header(header)
                .back(backItem(messages))
                .build();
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
        MenuItem illustration = new MenuItem(Icon.of("info"), title, List.of(lore));
        MenuItem header = MenuItem.of(Icon.of("header"), breadcrumb(messages, query, favoritesOnly));
        MenuItem clearSearch = new MenuItem(Icon.of("clear"), messages.format("gui.songs.clear-search"),
                List.of(messages.format("gui.songs.clear-search.lore")));
        MenuPage.Builder builder = new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.EMPTY)
                .breadcrumb(breadcrumb(messages, query, favoritesOnly))
                .accent(ACCENT)
                .content(List.of(illustration))
                .header(header)
                .primary(closeItem(messages), new MenuAction.Close());
        if (searchMode) {
            builder.context(2, clearSearch, new MenuAction.ClearSearch());
            builder.slot(Slots.BACK, backItem(messages), new MenuAction.ClearSearch());
        } else {
            builder.back(backItem(messages));
        }
        return builder.build();
    }

    private MenuPage errorPage(Messages messages, ViewRequest request, String reason, String query) {
        MenuItem error = new MenuItem(Icon.of("close"), messages.format("gui.songs.error"),
                List.of(messages.format("gui.songs.error.lore", "reason", reason)));
        MenuItem retry = MenuItem.of(Icon.of("refresh"), messages.format("gui.error.retry"));
        MenuItem header = MenuItem.of(Icon.of("header"), breadcrumb(messages, query, false));
        MenuPage.Builder builder = new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.ERROR)
                .breadcrumb(breadcrumb(messages, query, false))
                .accent(ACCENT)
                .content(List.of(error))
                .header(header)
                .primary(retry, new MenuAction.Refresh());
        if (query != null && !query.isBlank()) {
            builder.slot(Slots.BACK, backItem(messages), new MenuAction.ClearSearch());
        } else {
            builder.back(backItem(messages));
        }
        return builder.build();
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

    private static String repeatName(Messages messages, RepeatMode mode) {
        return messages.format("gui.songs.repeat.mode." + mode.name().toLowerCase(Locale.ROOT));
    }

    /** Renders an active value consistently highlighted in gold. */
    private static String highlight(Messages messages, String value) {
        return messages.format("gui.value.highlight", "value", value);
    }

    private static MenuItem backItem(Messages messages) {
        return new MenuItem(Icon.of("back"), messages.format("gui.nav.back"),
                List.of(messages.format("gui.nav.back.lore")));
    }

    private static MenuItem closeItem(Messages messages) {
        return new MenuItem(Icon.of("close"), messages.format("gui.nav.close"),
                List.of(messages.format("gui.nav.close.lore")));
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
