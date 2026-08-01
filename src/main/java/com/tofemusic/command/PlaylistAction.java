package com.tofemusic.command;

/**
 * The {@code /music playlist} sub-actions. Ordering and syntax are documented
 * in {@code PlaylistCommandParser}; this enum also drives tab completion.
 */
public enum PlaylistAction {

    STATUS("status"),
    CREATE("create"),
    DELETE("delete"),
    RENAME("rename"),
    LIST("list"),
    SHOW("show"),
    ADD("add"),
    REMOVE("remove"),
    CLEAR("clear"),
    PLAY("play"),
    STOP("stop"),
    PAUSE("pause"),
    RESUME("resume"),
    NEXT("next"),
    PREVIOUS("previous"),
    SHUFFLE("shuffle"),
    REPEAT("repeat"),
    HELP("help");

    private final String name;

    PlaylistAction(String name) {
        this.name = name;
    }

    public String action() {
        return name;
    }

    public static PlaylistAction from(String name) {
        for (PlaylistAction action : values()) {
            if (action.name.equalsIgnoreCase(name)) {
                return action;
            }
        }
        return null;
    }
}
