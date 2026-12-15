package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Paging;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.menu.TransportBar;
import com.tofemusic.messages.Messages;

import java.util.ArrayList;
import java.util.List;

public final class SearchView implements MenuView {

    private static final String ID = "search";
    private static final String PARENT_ID = "main";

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
        SongsData songs = request.songs() == null ? SongsData.empty() : request.songs();
        if (songs.hasError()) {
            return errorPage(messages, request, songs.error());
        }
        if (songs.isLoading()) {
            return loadingPage(messages, request, songs.searchQuery());
        }
        if (songs.isSearch()) {
            return resultsPage(messages, request, songs);
        }
        return hubPage(messages, request);
    }

    private MenuPage hubPage(Messages messages, ViewRequest request) {
        MenuItem hero = new MenuItem(Icon.of(IconRegistry.SEARCH), messages.format("gui.search.hero"),
                List.of(messages.format("gui.search.hero.lore"), messages.format("gui.search.hero.lore2")));
        MenuItem recent = new MenuItem(Icon.of(IconRegistry.RECENT), messages.format("gui.search.recent"),
                List.of(messages.format("gui.search.recent.lore")));
        MenuItem artists = new MenuItem(Icon.of(IconRegistry.ARTIST), messages.format("gui.search.artists"),
                List.of(messages.format("gui.search.artists.lore")));
        MenuItem genres = new MenuItem(Icon.of(IconRegistry.SONGS), messages.format("gui.search.genres"),
                List.of(messages.format("gui.search.genres.lore"), messages.format("gui.soon")));
        MenuItem favorites = new MenuItem(Icon.of(IconRegistry.FAVORITE), messages.format("gui.search.favorites"),
                List.of(messages.format("gui.search.favorites.lore")));
        MenuItem recommended = new MenuItem(Icon.of(IconRegistry.NOW_PLAYING), messages.format("gui.search.recommended"),
                List.of(messages.format("gui.search.recommended.lore")));
        MenuItem prompt = new MenuItem(Icon.of(IconRegistry.SEARCH), messages.format("gui.search.prompt"),
                List.of(messages.format("gui.search.prompt.lore")));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), messages.format("gui.search.breadcrumb"));
        MenuItem back = new MenuItem(Icon.of(IconRegistry.BACK), messages.format("gui.nav.back"),
                List.of(messages.format("gui.nav.back.lore")));

        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.CONTENT)
                .breadcrumb(messages.format("gui.search.breadcrumb"))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .content(List.of(hero, recent, artists, genres, favorites, recommended))
                .header(header)
                .back(back)
                .primary(prompt, new MenuAction.Search())
                .context(0, recent, new MenuAction.OpenFavorites())
                .context(1, artists, new MenuAction.Open("songs"))
                .context(2, genres)
                .context(3, favorites, new MenuAction.OpenFavorites())
                .context(4, recommended, new MenuAction.Open("now-playing"))
                .slot(Slots.CURRENT_PAGE, MenuItem.of(Icon.of(IconRegistry.PAGE), messages.format("gui.search.context")))
                .build();
    }

    private MenuPage resultsPage(Messages messages, ViewRequest request, SongsData songs) {
        Paging.PageSlice<String> slice = Paging.slice(songs.names(), request.page(), request.pageSize());
        if (slice.items().isEmpty()) {
            return emptyResultsPage(messages, request, songs.searchQuery());
        }
        List<MenuItem> rows = new ArrayList<>();
        for (String name : slice.items()) {
            rows.add(SongsView.songRow(messages, name, songs.metadata().get(name),
                    name.equals(songs.currentSongId()), songs.isFavorite(name)));
        }

        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB),
                messages.format("gui.search.results.breadcrumb", "query", songs.searchQuery()));
        MenuItem back = new MenuItem(Icon.of(IconRegistry.BACK), messages.format("gui.nav.back"),
                List.of(messages.format("gui.nav.back.lore")));
        MenuItem clear = new MenuItem(Icon.of(IconRegistry.CLEAR), messages.format("gui.search.results.clear"),
                List.of(messages.format("gui.search.results.clear.lore")));
        MenuItem refine = new MenuItem(Icon.of(IconRegistry.SEARCH), messages.format("gui.search.results.refine"),
                List.of(messages.format("gui.search.results.refine.lore")));
        MenuItem library = new MenuItem(Icon.of(IconRegistry.SONGS), messages.format("gui.search.results.library"),
                List.of(messages.format("gui.search.results.library.lore")));
        MenuItem favorites = new MenuItem(Icon.of(IconRegistry.FAVORITE), messages.format("gui.search.favorites"),
                List.of(messages.format("gui.search.favorites.lore")));

        MenuPage.Builder builder = new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.CONTENT)
                .breadcrumb(messages.format("gui.search.results.breadcrumb", "query", songs.searchQuery()))
                .accent(request.accentArgb())
                .page(slice.page())
                .pages(slice.pages())
                .bar(TransportBar.build(messages, request.transport()))
                .header(header)
                .back(back)
                .primary(clear, new MenuAction.ClearSearch())
                .headerContext(0, refine, new MenuAction.Search())
                .headerContext(1, favorites, new MenuAction.OpenFavorites())
                .headerContext(2, library, new MenuAction.Open("songs"))
                .paging(MenuItem.of(Icon.of(IconRegistry.PREV), messages.format("gui.nav.prev-page")),
                        MenuItem.of(Icon.of(IconRegistry.PAGE), messages.format("gui.nav.page", "page",
                                String.valueOf(slice.page()), "pages", String.valueOf(slice.pages()))),
                        MenuItem.of(Icon.of(IconRegistry.NEXT), messages.format("gui.nav.next-page")));
        for (int i = 0; i < slice.items().size(); i++) {
            builder.slot(Slots.cardSlot(i), rows.get(i), new MenuAction.PlaySong(slice.items().get(i)));
        }
        return builder.build();
    }

    private MenuPage emptyResultsPage(Messages messages, ViewRequest request, String query) {
        MenuItem illustration = new MenuItem(Icon.of(IconRegistry.INFO),
                messages.format("gui.search.results.empty", "query", query),
                List.of(messages.format("gui.search.results.empty.lore")));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB),
                messages.format("gui.search.results.breadcrumb", "query", query));
        MenuItem clear = new MenuItem(Icon.of(IconRegistry.CLEAR), messages.format("gui.search.results.clear"),
                List.of(messages.format("gui.search.results.clear.lore")));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.EMPTY)
                .breadcrumb(messages.format("gui.search.results.breadcrumb", "query", query))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .content(List.of(illustration))
                .header(header)
                .back(new MenuItem(Icon.of(IconRegistry.BACK), messages.format("gui.nav.back"),
                        List.of(messages.format("gui.nav.back.lore"))))
                .primary(clear, new MenuAction.ClearSearch())
                .build();
    }

    private MenuPage loadingPage(Messages messages, ViewRequest request, String query) {
        MenuItem loading = MenuItem.of(Icon.of(IconRegistry.NOTE), messages.format("gui.search.loading"),
                List.of(messages.format("gui.search.loading.lore")));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), query == null || query.isBlank()
                ? messages.format("gui.search.breadcrumb")
                : messages.format("gui.search.results.breadcrumb", "query", query));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.LOADING)
                .breadcrumb(query == null || query.isBlank()
                        ? messages.format("gui.search.breadcrumb")
                        : messages.format("gui.search.results.breadcrumb", "query", query))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .content(List.of(loading))
                .header(header)
                .back(new MenuItem(Icon.of(IconRegistry.BACK), messages.format("gui.nav.back"),
                        List.of(messages.format("gui.nav.back.lore"))))
                .build();
    }

    private MenuPage errorPage(Messages messages, ViewRequest request, String reason) {
        MenuItem error = new MenuItem(Icon.of(IconRegistry.CLOSE), messages.format("gui.search.error"),
                List.of(messages.format("gui.search.error.lore", "reason", reason)));
        MenuItem retry = MenuItem.of(Icon.of(IconRegistry.REFRESH), messages.format("gui.error.retry"));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), messages.format("gui.search.breadcrumb"));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.ERROR)
                .breadcrumb(messages.format("gui.search.breadcrumb"))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .content(List.of(error))
                .header(header)
                .back(new MenuItem(Icon.of(IconRegistry.BACK), messages.format("gui.nav.back"),
                        List.of(messages.format("gui.nav.back.lore"))))
                .primary(retry, new MenuAction.Refresh())
                .build();
    }
}
