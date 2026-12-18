package com.tofemusic.gui.menu;

/**
 * The single icon abstraction for the whole GUI. Views reference only these
 * symbolic keys; the render layer ({@code IconFactory}) decides the actual
 * implementation (vanilla materials today, custom model data or player heads
 * in a future release). The GUI never knows which implementation is used.
 */
public final class IconRegistry {

    private IconRegistry() {
    }

    // Player bar
    public static final String REPEAT = "repeat";
    public static final String PREV = "prev";
    public static final String NEXT = "next";
    public static final String NOW_PLAYING = "now-playing";

    // Header / navigation
    public static final String BACK = "back";
    public static final String BREADCRUMB = "header";
    public static final String PAGE = "page";
    public static final String REFRESH = "refresh";

    // Destinations / screens
    public static final String SONGS = "songs";
    public static final String FAVORITES = "favorites";
    public static final String FAVORITE = "favorite";
    public static final String STATISTICS = "statistics";
    public static final String SETTINGS = "settings";

    // Content
    public static final String QUEUE = "queue";
    public static final String PROGRESS = "progress";
    public static final String ARTIST = "artist";
    public static final String CLOCK = "clock";
    public static final String TIMER = "timer";
    public static final String NOTE = "note";
    public static final String RECENT = "recent";
    public static final String INFO = "info";
    public static final String WARNING = "warning";

    // Settings
    public static final String AUDIO = "audio";
    public static final String PLAYBACK = "playback";
    public static final String APPEARANCE = "appearance";
    public static final String ADVANCED = "advanced";
    public static final String VOLUME = "volume";
    public static final String SPEED = "speed";
    public static final String SHUFFLE = "shuffle";
    public static final String OVERLAY = "overlay";
    public static final String OVERLAY_STYLE = "overlay-style";
    public static final String AUTO_RESUME = "auto-resume";
    public static final String AUTO_PLAY = "auto-play";
    public static final String ACTION_BAR = "actionbar";
    public static final String DISCO = "disco";

    // Player controls
    public static final String UNAVAILABLE = "unavailable";
    public static final String PAUSE = "pause";
    public static final String RESUME = "resume";
    public static final String STOP = "stop";
    public static final String CLEAR = "clear";

    // Administrator
    public static final String ADMIN = "admin";
    public static final String REGION = "region";
    public static final String PARTICIPANTS = "participants";
    public static final String PLAYLIST = "playlist";
    public static final String MODE = "mode";
    public static final String SILENT = "silent";
    public static final String START = "start";
    public static final String DELETE = "delete";
    public static final String CANCEL = "cancel";
    public static final String WORLD = "world";
    public static final String GLOBAL = "global";
    public static final String FADE = "fade";
    public static final String SELECTION = "selection";
    public static final String POS1 = "pos1";
    public static final String POS2 = "pos2";
    public static final String CREATE = "create";
}
