package com.tofemusic.core.command;

import java.util.Locale;

/**
 * The permission model. Every node lives under the plugin root, so commands
 * never hardcode permission strings:
 *
 * <pre>
 *   tofemusic.&lt;command&gt;            command-level
 *   tofemusic.&lt;command&gt;.&lt;sub&gt;      subcommand-level
 *   tofemusic.admin / tofemusic.*  implies every node
 * </pre>
 */
public final class Permissions {

    public static final String ROOT = "tofemusic";
    public static final String ADMIN = ROOT + ".admin";
    public static final String WILDCARD = ROOT + ".*";

    private Permissions() {
    }

    /** Joins path segments into a node: {@code node("radio", "play")} = {@code tofemusic.radio.play}. */
    public static String node(String... path) {
        if (path == null || path.length == 0) {
            return ROOT;
        }
        StringBuilder node = new StringBuilder(ROOT);
        for (String part : path) {
            if (part != null && !part.isBlank()) {
                node.append('.').append(part.trim().toLowerCase(Locale.ROOT));
            }
        }
        return node.toString();
    }

    /**
     * True when the source may use a node: blank permissions are open, and the
     * admin/wildcard nodes imply everything.
     */
    public static boolean has(CommandSource source, String permission) {
        return has(source::hasPermission, permission);
    }

    /**
     * The same rule for any permission holder (for example a player clicking
     * in a menu), so menus and commands can never disagree.
     */
    public static boolean has(java.util.function.Predicate<String> holder, String permission) {
        if (permission == null || permission.isBlank()) {
            return true;
        }
        return holder.test(permission)
                || holder.test(ADMIN)
                || holder.test(WILDCARD);
    }
}
