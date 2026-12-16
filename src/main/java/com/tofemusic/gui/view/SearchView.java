package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Paging;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;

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
        if (!songs.isSearch()) {
            return promptPage(messages, request);
        }
        return resultsPage(messages, request, songs);
    }

    private MenuPage promptPage(Messages messages, ViewRequest request) {
        MenuItem prompt = new MenuItem(Icon.of(IconRegistry.SEARCH), messages.format("gui.search.prompt"),
                List.of(messages.format("gui.search.prompt.lore")));
        MenuPage.Builder builder = MenuFrame.titled(messages, request, ID, PARENT_ID,
                        messages.format("gui.search.breadcrumb"))
                .state(PageState.CONTENT)
                .center(prompt)
                .back(MenuFrame.backItem(messages))
                .primary(MenuItem.of(Icon.of(IconRegistry.SEARCH), messages.format("gui.search.open")),
                        new MenuAction.Search());
        return builder.build();
    }

    private MenuPage resultsPage(Messages messages, ViewRequest request, SongsData songs) {
        Paging.PageSlice<String> slice = Paging.slice(songs.names(), request.page(), request.pageSize());
        String title = messages.format("gui.search.results.breadcrumb", "query", songs.searchQuery());
        if (slice.items().isEmpty()) {
            return emptyResultsPage(messages, request, songs.searchQuery(), title);
        }

        MenuPage.Builder builder = MenuFrame.titled(messages, request, ID, PARENT_ID, title)
                .state(PageState.CONTENT)
                .back(MenuFrame.backItem(messages))
                .primary(MenuItem.of(Icon.of(IconRegistry.SEARCH), messages.format("gui.search.results.refine")),
                        new MenuAction.Search());
        MenuFrame.paging(builder, messages, slice.page(), slice.pages());
        for (int i = 0; i < slice.items().size(); i++) {
            String name = slice.items().get(i);
            builder.slot(Slots.cardSlot(i),
                    SongsView.songRow(messages, name, songs.metadata().get(name),
                            name.equals(songs.currentSongId()), songs.isFavorite(name)),
                    new MenuAction.PlaySong(name));
        }
        return builder.build();
    }

    private MenuPage emptyResultsPage(Messages messages, ViewRequest request, String query, String title) {
        MenuItem illustration = new MenuItem(Icon.of(IconRegistry.INFO),
                messages.format("gui.search.results.empty", "query", query),
                List.of(messages.format("gui.search.results.empty.lore")));
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.EMPTY, title, illustration,
                MenuFrame.backItem(messages), new MenuAction.Back(),
                MenuItem.of(Icon.of(IconRegistry.SEARCH), messages.format("gui.search.results.refine")),
                new MenuAction.Search());
    }

    private MenuPage loadingPage(Messages messages, ViewRequest request, String query) {
        String title = query == null || query.isBlank()
                ? messages.format("gui.search.breadcrumb")
                : messages.format("gui.search.results.breadcrumb", "query", query);
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.LOADING, title,
                MenuFrame.loadingCard(messages, "gui.search.loading.lore"),
                MenuFrame.backItem(messages), new MenuAction.Back(), null, null);
    }

    private MenuPage errorPage(Messages messages, ViewRequest request, String reason) {
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.ERROR,
                messages.format("gui.search.breadcrumb"),
                MenuFrame.errorCard(messages, "gui.search.error", reason),
                MenuFrame.backItem(messages), new MenuAction.Back(),
                MenuFrame.retryItem(messages), new MenuAction.Refresh());
    }
}
