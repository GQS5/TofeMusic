package com.tofemusic.gui.menu;

/**
 * The single icon abstraction for the whole GUI. Views reference only these
 * symbolic keys; the render layer ({@code IconFactory} + {@code HeadTextureStore})
 * decides the actual implementation (player heads, vanilla materials, or custom
 * model data in a future release). The GUI never knows which implementation is
 * used, so a future redesign swaps the render layer only.
 */
public final class IconRegistry {

    private IconRegistry() {
    }

    // Player bar
    public static final String CLOSE = "close";
    public static final String REPEAT = "repeat";
    public static final String PREV = "prev";
    public static final String PLAY = "play";
    public static final String PAUSE = "pause";
    public static final String NEXT = "next";
    public static final String FAVORITE = "favorite";
    public static final String SHUFFLE = "shuffle";
    public static final String STATUS = "status";
    public static final String QUEUE = "queue";
    public static final String LYRICS = "lyrics";

    // Header / navigation
    public static final String BACK = "back";
    public static final String BREADCRUMB = "header";
    public static final String PAGE = "page";
    public static final String SEARCH = "search";
    public static final String CLEAR = "clear";

    // Destinations / screens
    public static final String SONGS = "songs";
    public static final String FAVORITES = "favorites";
    public static final String RECENT = "recent";
    public static final String NOW_PLAYING = "now-playing";
    public static final String PLAYLISTS = "playlists";
    public static final String PLAYLIST = "playlist";
    public static final String CREATE = "create";
    public static final String STATISTICS = "statistics";
    public static final String SETTINGS = "settings";

    // Row state markers (visual state language, never lore)
    public static final String PLAYING_MARKER = "playing-marker";
    public static final String PAUSED_MARKER = "paused-marker";
    public static final String FAVORITE_MARKER = "favorite-marker";
    public static final String LOCKED = "locked";
    public static final String DOWNLOADED = "downloaded";

    // Verbs / actions
    public static final String PLAY_SONG = "play";
    public static final String STOP = "stop";
    public static final String EDIT = "edit";
    public static final String RENAME = "rename";
    public static final String DELETE = "delete";
    public static final String CONFIRM = "confirm";
    public static final String CANCEL = "cancel";
    public static final String CHECK = "check";
    public static final String SELECT_ALL = "select-all";
    public static final String CLEAR_ALL = "clear-all";
    public static final String REFRESH = "refresh";
    public static final String WARNING = "warning";
    public static final String INFO = "info";
    public static final String NOTE = "note";
    public static final String VOLUME = "volume";
    public static final String SPEED = "speed";
    public static final String OVERLAY = "overlay";
    public static final String OVERLAY_STYLE = "overlay-style";
    public static final String AUTO_RESUME = "auto-resume";
    public static final String AUTO_PLAY = "auto-play";
    public static final String SECTION = "section";
    public static final String CLOCK = "clock";
    public static final String ARTIST = "artist";
    public static final String PROGRESS = "progress";
    public static final String TIMER = "timer";
    public static final String FILTER = "filter";
    public static final String SORT = "sort";
    public static final String VIEW_MODE = "view-mode";
    public static final String ACTION_BAR = "actionbar";
    public static final String AUDIO = "audio";
    public static final String PLAYBACK = "playback";
    public static final String APPEARANCE = "appearance";
    public static final String ACCESSIBILITY = "accessibility";
    public static final String NOTIFICATIONS = "notifications";
    public static final String ADVANCED = "advanced";
    public static final String DEVELOPER = "developer";
}
