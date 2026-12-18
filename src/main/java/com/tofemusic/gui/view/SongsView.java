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
 * The library browser, reused for the Songs and Favorites lists: up to
 * {@link Slots#PAGE_SIZE} song rows, a left click plays and a right click
 * favorites. Metadata is provisioned lazily for the visible page only by the
 * controller.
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
        if (songs.hasError()) {
            return errorPage(messages, request, songs.error());
        }
        if (songs.isLoading()) {
            return loadingPage(messages, request, songs.favoritesOnly());
        }
        if (songs.names().isEmpty()) {
            return emptyPage(messages, request, songs.favoritesOnly());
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
        Paging.PageSlice<String> slice = Paging.slice(songs.names(), request.page(), request.pageSize());

        MenuPage.Builder builder = MenuFrame.titled(messages, request, ID, PARENT_ID,
                        breadcrumb(messages, songs.favoritesOnly()))
                .state(PageState.CONTENT)
                .back(MenuFrame.backItem(messages));

        MenuFrame.paging(builder, messages, slice.page(), slice.pages());
        for (int i = 0; i < slice.items().size(); i++) {
            String name = slice.items().get(i);
            Song song = songs.metadata().get(name);
            builder.slot(Slots.cardSlot(i),
                    songRow(messages, name, song, name.equals(songs.currentSongId()), songs.isFavorite(name),
                            songs.isUnavailable(name), songs.playable()),
                    new MenuAction.PlaySong(name));
        }
        return builder.build();
    }

    static MenuItem songRow(Messages messages, String name, Song song, boolean playing, boolean favorite) {
        return songRow(messages, name, song, playing, favorite, false, true);
    }

    static MenuItem songRow(Messages messages, String name, Song song, boolean playing, boolean favorite,
                            boolean unavailable, boolean playable) {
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
                    "layers", String.valueOf(song.layers().size())));
        } else if (unavailable) {
            lore.add(messages.format("gui.songs.row.unavailable"));
        } else {
            lore.add(messages.format("gui.songs.row.no-metadata"));
        }
        lore.add(messages.format(playable ? "gui.songs.row.play-hint" : "gui.songs.row.managed-hint"));
        String iconKey = unavailable && song == null ? IconRegistry.UNAVAILABLE : iconKeyFor(name);
        Icon icon = playing ? Icon.glowing(iconKey) : Icon.of(iconKey);
        return new MenuItem(icon, displayName, lore);
    }

    private MenuPage loadingPage(Messages messages, ViewRequest request, boolean favoritesOnly) {
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.LOADING,
                breadcrumb(messages, favoritesOnly),
                MenuFrame.loadingCard(messages, "gui.songs.loading-lore"),
                MenuFrame.backItem(messages), new MenuAction.Back(), null, null);
    }

    private MenuPage emptyPage(Messages messages, ViewRequest request, boolean favoritesOnly) {
        String title = favoritesOnly
                ? messages.format("gui.songs.favorites-empty")
                : messages.format("gui.songs.empty");
        String lore = favoritesOnly
                ? messages.format("gui.songs.favorites-empty-lore")
                : messages.format("gui.songs.empty-lore");
        MenuItem illustration = new MenuItem(Icon.of(IconRegistry.INFO), title, List.of(lore));
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.EMPTY,
                breadcrumb(messages, favoritesOnly), illustration,
                MenuFrame.backItem(messages), new MenuAction.Back(), null, null);
    }

    private MenuPage errorPage(Messages messages, ViewRequest request, String reason) {
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.ERROR,
                breadcrumb(messages, false),
                MenuFrame.errorCard(messages, "gui.songs.error", reason),
                MenuFrame.backItem(messages), new MenuAction.Back(),
                MenuFrame.retryItem(messages), new MenuAction.Refresh());
    }

    private static String breadcrumb(Messages messages, boolean favoritesOnly) {
        return favoritesOnly
                ? messages.format("gui.songs.favorites-breadcrumb")
                : messages.format("gui.songs.breadcrumb");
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
