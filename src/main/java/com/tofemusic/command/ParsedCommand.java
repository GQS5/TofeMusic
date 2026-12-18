package com.tofemusic.command;

import java.util.Map;

/**
 * A parsed {@code /music} invocation. A sealed result so every branch is
 * exhaustive; {@code Error} carries the message key (and optional placeholders)
 * to render a friendly failure.
 */
public sealed interface ParsedCommand permits ParsedCommand.Play, ParsedCommand.Stop, ParsedCommand.Pause,
        ParsedCommand.Resume, ParsedCommand.List, ParsedCommand.Info, ParsedCommand.Reload, ParsedCommand.Gui, ParsedCommand.AdminGui,
        ParsedCommand.Help, ParsedCommand.Playlist, ParsedCommand.Error, ParsedCommand.Toggle {

    record Play(String song) implements ParsedCommand {
    }

    record Stop() implements ParsedCommand {
    }

    record Pause() implements ParsedCommand {
    }

    record Resume() implements ParsedCommand {
    }

    record List(int page) implements ParsedCommand {
    }

    record Info(String song) implements ParsedCommand {
    }

    record Reload(String scope) implements ParsedCommand {
    }

    record Gui() implements ParsedCommand {
    }

    /** {@code /music admin}: the Music Disco and Default Music administrator menu. */
    record AdminGui() implements ParsedCommand {
    }

    record Help(String topic) implements ParsedCommand {
    }

    record Playlist(PlaylistAction action, java.util.List<String> args) implements ParsedCommand {
    }

    record Error(String messageKey, java.util.Map<String, String> placeholders) implements ParsedCommand {

        Error(String messageKey) {
            this(messageKey, java.util.Map.of());
        }
    }

    record Toggle(String target) implements ParsedCommand {
    }

    static Play play(String song) {
        return new Play(song);
    }

    static Stop stop() {
        return new Stop();
    }

    static Pause pause() {
        return new Pause();
    }

    static Resume resume() {
        return new Resume();
    }

    static List list(int page) {
        return new List(page);
    }

    static Info info(String song) {
        return new Info(song);
    }

    static Reload reload(String scope) {
        return new Reload(scope);
    }

    static Gui gui() {
        return new Gui();
    }

    static AdminGui adminGui() {
        return new AdminGui();
    }

    static Help help() {
        return new Help(null);
    }

    static Help help(String topic) {
        return new Help(topic);
    }

    static Playlist playlist(PlaylistAction action, java.util.List<String> args) {
        return new Playlist(action, args);
    }

    static Error error(String messageKey) {
        return new Error(messageKey, Map.of());
    }

    static Error error(String messageKey, Map<String, String> placeholders) {
        return new Error(messageKey, placeholders);
    }

    static Toggle toggle(String target) {
        return new Toggle(target);
    }
}
