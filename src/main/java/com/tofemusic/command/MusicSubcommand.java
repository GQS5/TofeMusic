package com.tofemusic.command;

/**
 * The production {@code /music} subcommands, their permission nodes, and the
 * metadata that drives help, tab completion, and player-only checks.
 */
public enum MusicSubcommand {

    PLAY("play", Permissions.PLAY, "play <song>", "help.desc.play", true),
    STOP("stop", Permissions.STOP, "stop", "help.desc.stop", true),
    PAUSE("pause", Permissions.PAUSE, "pause", "help.desc.pause", true),
    RESUME("resume", Permissions.RESUME, "resume", "help.desc.resume", true),
    LIST("list", Permissions.LIST, "list [page]", "help.desc.list", false),
    INFO("info", Permissions.INFO, "info <song>", "help.desc.info", false),
    PLAYLIST("playlist", Permissions.PLAYLIST, "playlist <action>", "help.desc.playlist", false),
    RELOAD("reload", Permissions.RELOAD, "reload [songs]", "help.desc.reload", false),
    GUI("gui", Permissions.GUI, "gui", "help.desc.gui", true),
    ADMIN("admin", Permissions.GUI_ADMIN, "admin", "help.desc.admin", true),
    HELP("help", null, "help [command]", "help.desc.help", false),
    TOGGLE("toggle", Permissions.USE, "toggle actionbar", "help.desc.toggle", true);

    private final String name;
    private final String permission;
    private final String syntax;
    private final String descriptionKey;
    private final boolean playerOnly;

    MusicSubcommand(String name, String permission, String syntax, String descriptionKey, boolean playerOnly) {
        this.name = name;
        this.permission = permission;
        this.syntax = syntax;
        this.descriptionKey = descriptionKey;
        this.playerOnly = playerOnly;
    }

    public String sub() {
        return name;
    }

    public String permission() {
        return permission;
    }

    public String syntax() {
        return syntax;
    }

    public String descriptionKey() {
        return descriptionKey;
    }

    public boolean isPlayerOnly() {
        return playerOnly;
    }
}
