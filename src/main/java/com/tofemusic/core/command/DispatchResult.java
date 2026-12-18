package com.tofemusic.core.command;

/** What happened when a command invocation was routed. */
public enum DispatchResult {

    /** The command (or subcommand) handler ran. */
    EXECUTED,
    /** No command is registered under that label (or its module is disabled). */
    UNKNOWN,
    /** The sender lacks the command/subcommand permission. */
    NO_PERMISSION,
    /** The command only accepts players (or only the console) and the sender is wrong. */
    WRONG_SENDER,
    /** The handler threw; the error was reported to the core. */
    FAILED
}
