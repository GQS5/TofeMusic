package com.tofemusic.gui.admin;

import com.tofemusic.gui.menu.AdminOp;
import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Paging;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.view.NowPlayingView;
import com.tofemusic.messages.Messages;
import com.tofemusic.modules.group.GroupPlaybackMode;
import com.tofemusic.modules.group.GroupRegion;
import com.tofemusic.modules.group.GroupRegionSelection;
import com.tofemusic.modules.group.GroupStatus;
import com.tofemusic.modules.group.PlayerMusicSourceState;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The administrator screens: pure functions from an {@link AdminSnapshot} to a
 * {@link MenuPage}. They share the 54-slot header of the player menu but have
 * no personal player bar - administration never mixes with a player's own
 * playback controls, and the player menu never shows any of these controls.
 *
 * <pre>
 * admin            home: Regions, Create Region, Default Music
 * admin-regions    region list (paged)        -> admin-region
 * admin-region     inspect + start/stop/prev/next, playlist, mode, repeat, silent, delete
 * admin-playlists  playlist picker for a region or a default target
 * admin-confirm    delete confirmation
 * admin-create     selection status (Pos1/Pos2) and creation
 * admin-default    global/world assignments, resolution, fade and repeat
 * </pre>
 */
public final class AdminMenus {

    public static final String HOME = "admin";
    public static final String REGIONS = "admin-regions";
    public static final String REGION = "admin-region";
    public static final String PLAYLISTS = "admin-playlists";
    public static final String CONFIRM = "admin-confirm";
    public static final String CREATE = "admin-create";
    public static final String DEFAULT = "admin-default";

    /** Global target id used by {@link MenuAction.AdminChooseTarget}. */
    public static final String GLOBAL_TARGET = "global";

    private AdminMenus() {
    }

    /** The parent screen for Back; null for the home screen. */
    public static String parentOf(String viewId) {
        return switch (viewId) {
            case HOME -> null;
            case REGIONS, CREATE, DEFAULT -> HOME;
            case REGION -> REGIONS;
            case CONFIRM -> REGION;
            case PLAYLISTS -> null; // picker returns to wherever it was opened from (stack)
            default -> HOME;
        };
    }

    /** True when the screen needs the region-management permission. */
    public static boolean needsRegions(String viewId) {
        return switch (viewId) {
            case REGIONS, REGION, CONFIRM, CREATE -> true;
            default -> false;
        };
    }

    /** True when the screen needs the default-music permission. */
    public static boolean needsDefault(String viewId) {
        return DEFAULT.equals(viewId);
    }

    public static MenuPage render(Messages messages, String viewId, int page, AdminSnapshot snapshot) {
        if (!snapshot.groupAvailable()) {
            return unavailable(messages, viewId);
        }
        return switch (viewId) {
            case REGIONS -> regions(messages, page, snapshot);
            case REGION -> region(messages, snapshot);
            case PLAYLISTS -> playlists(messages, page, snapshot);
            case CONFIRM -> confirm(messages, snapshot);
            case CREATE -> create(messages, snapshot);
            case DEFAULT -> defaults(messages, snapshot);
            default -> home(messages, snapshot);
        };
    }

    // ------------------------------------------------------------------
    // Screens
    // ------------------------------------------------------------------

    static MenuPage home(Messages messages, AdminSnapshot s) {
        MenuPage.Builder builder = frame(messages, HOME, messages.format("gui.admin.home.breadcrumb"));
        List<MenuItem> cards = new ArrayList<>();
        List<MenuAction> actions = new ArrayList<>();
        if (s.canRegions()) {
            cards.add(new MenuItem(Icon.of(IconRegistry.REGION), messages.format("gui.admin.home.regions"),
                    List.of(messages.format("gui.admin.home.regions-lore",
                                    "count", String.valueOf(s.regions().size()),
                                    "active", String.valueOf(s.activeSessions())),
                            messages.format("gui.admin.home.regions-hint"))));
            actions.add(new MenuAction.Open(REGIONS));
            cards.add(new MenuItem(Icon.of(IconRegistry.SELECTION), messages.format("gui.admin.home.create"),
                    List.of(messages.format(s.selection().ready()
                                    ? "gui.admin.home.create-ready" : "gui.admin.home.create-lore"),
                            messages.format("gui.admin.home.create-hint"))));
            actions.add(new MenuAction.Open(CREATE));
        }
        if (s.canDefault()) {
            cards.add(new MenuItem(Icon.of(IconRegistry.GLOBAL), messages.format("gui.admin.home.default"),
                    List.of(messages.format("gui.admin.home.default-lore",
                                    "global", s.assignment().global().orElse(messages.format("gui.admin.none")),
                                    "worlds", String.valueOf(s.assignment().worldPlaylists().size())),
                            messages.format("gui.admin.home.default-hint"))));
            actions.add(new MenuAction.Open(DEFAULT));
        }
        int[] columns = centered(cards.size());
        for (int i = 0; i < cards.size(); i++) {
            builder.slot(Slots.cardSlot(Slots.COLUMNS + columns[i]), cards.get(i), actions.get(i));
        }
        return builder.build();
    }

    static MenuPage regions(Messages messages, int page, AdminSnapshot s) {
        MenuPage.Builder builder = frame(messages, REGIONS, messages.format("gui.admin.regions.breadcrumb"))
                .primary(new MenuItem(Icon.of(IconRegistry.CREATE), messages.format("gui.admin.regions.create"),
                        List.of(messages.format("gui.admin.regions.create-lore"))), new MenuAction.Open(CREATE));
        if (s.regions().isEmpty()) {
            builder.state(PageState.EMPTY).center(new MenuItem(Icon.of(IconRegistry.INFO),
                    messages.format("gui.admin.regions.empty"),
                    List.of(messages.format("gui.admin.regions.empty-lore"))));
            return builder.build();
        }
        Paging.PageSlice<GroupRegion> slice = Paging.slice(s.regions(), page, Slots.PAGE_SIZE);
        paging(builder, messages, slice.page(), slice.pages());
        for (int i = 0; i < slice.items().size(); i++) {
            GroupRegion region = slice.items().get(i);
            GroupStatus status = s.statuses().getOrDefault(region.name(), GroupStatus.idle(region));
            List<String> lore = new ArrayList<>();
            lore.add(messages.format("gui.admin.region.world", "value", s.worldName(region.worldId())));
            lore.add(messages.format("gui.admin.region.config-line",
                    "mode", modeLabel(messages, region.mode()),
                    "playlist", playlistLabel(messages, region.playlist()),
                    "repeat", NowPlayingView.repeatLabel(messages, region.repeat())));
            lore.add(sessionLine(messages, region, status));
            lore.add(messages.format("gui.admin.regions.hint"));
            Icon icon = status.sessionActive() ? Icon.glowing(IconRegistry.REGION) : Icon.of(IconRegistry.REGION);
            builder.slot(Slots.cardSlot(i), new MenuItem(icon,
                    messages.format("gui.admin.region.name", "name", region.name()), lore),
                    new MenuAction.AdminOpenRegion(region.name()));
        }
        return builder.build();
    }

    static MenuPage region(Messages messages, AdminSnapshot s) {
        GroupRegion region = s.region(s.selectedRegion());
        String title = messages.format("gui.admin.region.breadcrumb",
                "name", region == null ? "-" : region.name());
        MenuPage.Builder builder = frame(messages, REGION, title);
        if (region == null) {
            builder.state(PageState.ERROR).center(new MenuItem(Icon.of(IconRegistry.WARNING),
                    messages.format("gui.admin.region.missing"),
                    List.of(messages.format("gui.admin.region.missing-lore"))));
            return builder.build();
        }
        GroupStatus status = s.statuses().getOrDefault(region.name(), GroupStatus.idle(region));
        String name = region.name();

        // Row 1: inspection
        builder.slot(Slots.cardSlot(2), new MenuItem(Icon.of(IconRegistry.INFO),
                messages.format("gui.admin.region.bounds"),
                List.of(messages.format("gui.admin.region.world", "value", s.worldName(region.worldId())),
                        messages.format("gui.admin.region.bounds-line", "value", region.bounds().describe()))));
        List<String> sessionLore = new ArrayList<>();
        sessionLore.add(sessionLine(messages, region, status));
        if (status.sessionActive() && status.mode() == GroupPlaybackMode.SYNC) {
            sessionLore.add(messages.format("gui.admin.region.position",
                    "value", formatSeconds(status.positionSeconds())));
        }
        if (status.lastError() != null && !status.lastError().isBlank()) {
            sessionLore.add(messages.format("gui.admin.region.last-error", "value", status.lastError()));
        }
        builder.slot(Slots.cardSlot(4), new MenuItem(status.sessionActive()
                ? Icon.glowing(IconRegistry.NOW_PLAYING) : Icon.of(IconRegistry.NOW_PLAYING),
                messages.format("gui.admin.region.session"), sessionLore));
        List<String> participants = new ArrayList<>();
        participants.add(messages.format("gui.admin.region.participants-count",
                "count", String.valueOf(status.participantCount())));
        int shown = 0;
        for (UUID id : status.participants()) {
            if (shown++ >= 8) {
                participants.add(messages.format("gui.admin.region.participants-more",
                        "count", String.valueOf(status.participantCount() - 8)));
                break;
            }
            participants.add(messages.format("gui.admin.region.participant",
                    "name", s.participantNames().getOrDefault(id, id.toString().substring(0, 8))));
        }
        builder.slot(Slots.cardSlot(6), new MenuItem(Icon.of(IconRegistry.PARTICIPANTS),
                messages.format("gui.admin.region.participants"), participants));

        // Row 2: session controls
        builder.slot(Slots.cardSlot(11), control(messages, IconRegistry.START, "start"),
                new MenuAction.AdminRegionOp(name, AdminOp.START));
        builder.slot(Slots.cardSlot(12), control(messages, IconRegistry.PREV, "previous"),
                new MenuAction.AdminRegionOp(name, AdminOp.PREVIOUS));
        builder.slot(Slots.cardSlot(13), control(messages, IconRegistry.STOP, "stop"),
                new MenuAction.AdminRegionOp(name, AdminOp.STOP));
        builder.slot(Slots.cardSlot(14), control(messages, IconRegistry.NEXT, "next"),
                new MenuAction.AdminRegionOp(name, AdminOp.NEXT));

        // Row 3: configuration
        builder.slot(Slots.cardSlot(20), new MenuItem(Icon.of(IconRegistry.PLAYLIST),
                messages.format("gui.admin.region.playlist", "value", playlistLabel(messages, region.playlist())),
                List.of(messages.format("gui.admin.region.playlist-hint"))),
                new MenuAction.AdminRegionOp(name, AdminOp.ASSIGN_PLAYLIST));
        builder.slot(Slots.cardSlot(21), new MenuItem(Icon.of(IconRegistry.MODE),
                messages.format("gui.admin.region.mode", "value", modeLabel(messages, region.mode())),
                List.of(messages.format(region.mode() == GroupPlaybackMode.SYNC
                                ? "gui.admin.region.mode-sync-lore" : "gui.admin.region.mode-entry-lore"),
                        messages.format("gui.admin.region.mode-hint"))),
                new MenuAction.AdminRegionOp(name, AdminOp.CYCLE_MODE));
        builder.slot(Slots.cardSlot(22), new MenuItem(Icon.of(IconRegistry.REPEAT),
                messages.format("gui.admin.region.repeat", "value", NowPlayingView.repeatLabel(messages, region.repeat())),
                List.of(messages.format("gui.admin.region.repeat-hint"))),
                new MenuAction.AdminRegionOp(name, AdminOp.CYCLE_REPEAT));
        builder.slot(Slots.cardSlot(23), new MenuItem(Icon.of(IconRegistry.SILENT),
                messages.format(region.silent() ? "gui.admin.region.silent-on" : "gui.admin.region.silent-off"),
                List.of(messages.format("gui.admin.region.silent-lore"),
                        messages.format("gui.admin.region.silent-hint"))),
                new MenuAction.AdminRegionOp(name, AdminOp.TOGGLE_SILENT));
        builder.slot(Slots.cardSlot(24), new MenuItem(Icon.of(IconRegistry.DELETE),
                messages.format("gui.admin.region.delete"),
                List.of(messages.format("gui.admin.region.delete-lore"))),
                new MenuAction.AdminRegionOp(name, AdminOp.DELETE));
        return builder.build();
    }

    static MenuPage playlists(Messages messages, int page, AdminSnapshot s) {
        AdminState.Target target = s.pickerTarget();
        String targetLabel = targetLabel(messages, s, target);
        MenuPage.Builder builder = frame(messages, PLAYLISTS,
                messages.format("gui.admin.picker.breadcrumb", "target", targetLabel));
        String current = currentAssignment(s, target);
        List<MenuItem> cards = new ArrayList<>();
        List<MenuAction> actions = new ArrayList<>();
        if (!(target instanceof AdminState.RegionTarget)) {
            cards.add(new MenuItem(Icon.of(IconRegistry.CLEAR), messages.format("gui.admin.picker.none"),
                    List.of(messages.format(target instanceof AdminState.WorldTarget
                            ? "gui.admin.picker.none-world-lore" : "gui.admin.picker.none-global-lore"))));
            actions.add(new MenuAction.AdminPickPlaylist(null));
        }
        for (String playlist : s.playlists()) {
            boolean assigned = playlist.equalsIgnoreCase(current == null ? "" : current);
            cards.add(new MenuItem(assigned ? Icon.glowing(IconRegistry.PLAYLIST) : Icon.of(IconRegistry.PLAYLIST),
                    messages.format(assigned ? "gui.admin.picker.entry-current" : "gui.admin.picker.entry",
                            "playlist", playlist),
                    List.of(messages.format(assigned ? "gui.admin.picker.current-lore" : "gui.admin.picker.hint"))));
            actions.add(new MenuAction.AdminPickPlaylist(playlist));
        }
        if (s.playlists().isEmpty()) {
            builder.slot(Slots.centerSlot() + Slots.COLUMNS, new MenuItem(Icon.of(IconRegistry.INFO),
                    messages.format("gui.admin.picker.empty"),
                    List.of(messages.format("gui.admin.picker.empty-lore"))));
        }
        Paging.PageSlice<Integer> slice = Paging.slice(indices(cards.size()), page, Slots.PAGE_SIZE);
        paging(builder, messages, slice.page(), slice.pages());
        for (int i = 0; i < slice.items().size(); i++) {
            int index = slice.items().get(i);
            builder.slot(Slots.cardSlot(i), cards.get(index), actions.get(index));
        }
        return builder.build();
    }

    static MenuPage confirm(Messages messages, AdminSnapshot s) {
        String name = s.pendingDelete() == null ? "-" : s.pendingDelete();
        MenuPage.Builder builder = frame(messages, CONFIRM, messages.format("gui.admin.confirm.breadcrumb"));
        builder.slot(Slots.cardSlot(4), new MenuItem(Icon.of(IconRegistry.WARNING),
                messages.format("gui.admin.confirm.question", "name", name),
                List.of(messages.format("gui.admin.confirm.lore"))));
        builder.slot(Slots.cardSlot(21), new MenuItem(Icon.of(IconRegistry.DELETE),
                messages.format("gui.admin.confirm.yes", "name", name),
                List.of(messages.format("gui.admin.confirm.yes-lore"))), new MenuAction.AdminConfirm(true));
        builder.slot(Slots.cardSlot(23), new MenuItem(Icon.of(IconRegistry.CANCEL),
                messages.format("gui.admin.confirm.no"),
                List.of(messages.format("gui.admin.confirm.no-lore"))), new MenuAction.AdminConfirm(false));
        return builder.build();
    }

    static MenuPage create(Messages messages, AdminSnapshot s) {
        MenuPage.Builder builder = frame(messages, CREATE, messages.format("gui.admin.create.breadcrumb"));
        AdminSnapshot.SelectionInfo selection = s.selection();
        builder.slot(Slots.cardSlot(2), new MenuItem(Icon.of(IconRegistry.POS1),
                messages.format(selection.pos1() ? "gui.admin.create.pos1-set" : "gui.admin.create.pos1-missing"),
                List.of(messages.format("gui.admin.create.pos-hint"))),
                new MenuAction.AdminSelectionOp(AdminOp.SET_POS1));
        builder.slot(Slots.cardSlot(4), new MenuItem(Icon.of(IconRegistry.SELECTION),
                messages.format("gui.admin.create.tool", "item", prettyMaterial(s.selectionItem())),
                List.of(messages.format("gui.admin.create.tool-pos1"),
                        messages.format("gui.admin.create.tool-pos2"))));
        builder.slot(Slots.cardSlot(6), new MenuItem(Icon.of(IconRegistry.POS2),
                messages.format(selection.pos2() ? "gui.admin.create.pos2-set" : "gui.admin.create.pos2-missing"),
                List.of(messages.format("gui.admin.create.pos-hint"))),
                new MenuAction.AdminSelectionOp(AdminOp.SET_POS2));

        List<String> outcomeLore = new ArrayList<>();
        String outcomeTitle;
        String outcomeIcon;
        switch (selection.outcome()) {
            case GroupRegionSelection.Ready ready -> {
                outcomeTitle = messages.format("gui.admin.create.ready");
                outcomeIcon = IconRegistry.CREATE;
                outcomeLore.add(messages.format("gui.admin.region.world", "value", s.worldName(ready.worldId())));
                outcomeLore.add(messages.format("gui.admin.region.bounds-line", "value", ready.bounds().describe()));
            }
            case GroupRegionSelection.Incomplete incomplete -> {
                outcomeTitle = messages.format("gui.admin.create.incomplete");
                outcomeIcon = IconRegistry.INFO;
                outcomeLore.add(messages.format("gui.admin.create.missing", "value", incomplete.missing()));
                outcomeLore.add(messages.format("gui.admin.create.missing-help"));
            }
            case GroupRegionSelection.Invalid invalid -> {
                outcomeTitle = messages.format("gui.admin.create.invalid");
                outcomeIcon = IconRegistry.WARNING;
                outcomeLore.add(messages.format("gui.admin.create.invalid-reason", "reason", invalid.reason()));
            }
        }
        builder.slot(Slots.cardSlot(13), new MenuItem(Icon.of(outcomeIcon), outcomeTitle, outcomeLore));

        builder.slot(Slots.cardSlot(21), new MenuItem(Icon.of(IconRegistry.CLEAR),
                messages.format("gui.admin.create.clear"),
                List.of(messages.format("gui.admin.create.clear-lore"))),
                new MenuAction.AdminSelectionOp(AdminOp.CLEAR_SELECTION));
        if (selection.ready()) {
            builder.slot(Slots.cardSlot(23), new MenuItem(Icon.glowing(IconRegistry.CREATE),
                    messages.format("gui.admin.create.create"),
                    List.of(messages.format("gui.admin.create.create-lore"),
                            messages.format("gui.admin.create.create-name"))),
                    new MenuAction.AdminSelectionOp(AdminOp.CREATE));
        } else {
            builder.slot(Slots.cardSlot(23), new MenuItem(Icon.of(IconRegistry.CREATE),
                    messages.format("gui.admin.create.create-disabled"),
                    List.of(messages.format("gui.admin.create.create-disabled-lore"))),
                    new MenuAction.Inform("gui.admin.create.not-ready"));
        }
        return builder.build();
    }

    static MenuPage defaults(Messages messages, AdminSnapshot s) {
        MenuPage.Builder builder = frame(messages, DEFAULT, messages.format("gui.admin.default.breadcrumb"));
        String none = messages.format("gui.admin.none");
        builder.slot(Slots.cardSlot(1), new MenuItem(Icon.of(IconRegistry.GLOBAL),
                messages.format("gui.admin.default.global", "playlist", s.assignment().global().orElse(none)),
                List.of(messages.format("gui.admin.default.global-lore"),
                        messages.format("gui.admin.default.choose-hint"))),
                new MenuAction.AdminChooseTarget(GLOBAL_TARGET));

        List<String> resolved = new ArrayList<>();
        resolved.add(messages.format("gui.admin.default.resolved-world",
                "world", s.adminWorld() == null ? "-" : s.adminWorld().name()));
        resolved.add(messages.format("gui.admin.default.resolved-playlist",
                "playlist", s.resolution().hasPlaylist() ? s.resolution().playlist() : none,
                "origin", originLabel(messages, s.resolution().origin())));
        PlayerMusicSourceState source = s.adminSource();
        resolved.add(messages.format("gui.admin.default.resolved-source",
                "kind", source == null ? messages.format("gui.admin.source.silent") : sourceLabel(messages, source.kind()),
                "song", source == null || source.song() == null ? "-" : source.song()));
        builder.slot(Slots.cardSlot(3), new MenuItem(Icon.of(IconRegistry.INFO),
                messages.format("gui.admin.default.resolved"), resolved));

        builder.slot(Slots.cardSlot(5), new MenuItem(Icon.of(IconRegistry.FADE),
                messages.format("gui.admin.default.fade", "value",
                        String.format(Locale.ROOT, "%.1f", s.config().fadeSeconds())),
                List.of(messages.format("gui.admin.default.fade-lore"),
                        messages.format("gui.admin.default.fade-hint"))),
                new MenuAction.AdminDefaultOp(AdminOp.FADE_UP));
        builder.slot(Slots.cardSlot(7), new MenuItem(Icon.of(IconRegistry.REPEAT),
                messages.format("gui.admin.default.repeat", "value",
                        NowPlayingView.repeatLabel(messages, s.config().repeat())),
                List.of(messages.format("gui.admin.default.repeat-hint"))),
                new MenuAction.AdminDefaultOp(AdminOp.DEFAULT_REPEAT));

        int index = Slots.COLUMNS;
        for (AdminSnapshot.WorldEntry world : s.worlds()) {
            if (index >= Slots.PAGE_SIZE) {
                break;
            }
            String assigned = s.assignment().forWorld(world.id()).orElse(null);
            builder.slot(Slots.cardSlot(index++), new MenuItem(
                    assigned == null ? Icon.of(IconRegistry.WORLD) : Icon.glowing(IconRegistry.WORLD),
                    messages.format("gui.admin.default.world", "world", world.name()),
                    List.of(assigned == null
                                    ? messages.format("gui.admin.default.world-inherits")
                                    : messages.format("gui.admin.default.world-playlist", "playlist", assigned),
                            messages.format("gui.admin.default.choose-hint"))),
                    new MenuAction.AdminChooseTarget(world.id().toString()));
        }
        return builder.build();
    }

    private static MenuPage unavailable(Messages messages, String viewId) {
        return frame(messages, viewId == null ? HOME : viewId, messages.format("gui.admin.home.breadcrumb"))
                .state(PageState.ERROR)
                .center(new MenuItem(Icon.of(IconRegistry.WARNING), messages.format("gui.admin.unavailable"),
                        List.of(messages.format("gui.admin.unavailable-lore"))))
                .build();
    }

    // ------------------------------------------------------------------
    // Shared furniture
    // ------------------------------------------------------------------

    private static MenuPage.Builder frame(Messages messages, String id, String title) {
        return new MenuPage.Builder(id, parentOf(id))
                .withoutPlayerBar()
                .state(PageState.CONTENT)
                .breadcrumb(title)
                .title(MenuItem.of(Icon.of(IconRegistry.ADMIN), title))
                .back(new MenuItem(Icon.of(IconRegistry.BACK), messages.format("gui.nav.back"),
                        List.of(messages.format(HOME.equals(id)
                                ? "gui.admin.close-lore" : "gui.nav.back-lore"))));
    }

    private static void paging(MenuPage.Builder builder, Messages messages, int page, int pages) {
        builder.page(page).pages(pages);
        if (pages > 1) {
            builder.pageIndicator(MenuItem.of(Icon.of(IconRegistry.PAGE), messages.format("gui.nav.page",
                            "page", String.valueOf(page), "pages", String.valueOf(pages))))
                    .pageArrows(MenuItem.of(Icon.of(IconRegistry.PREV), messages.format("gui.nav.prev-page")),
                            MenuItem.of(Icon.of(IconRegistry.NEXT), messages.format("gui.nav.next-page")));
        }
    }

    private static MenuItem control(Messages messages, String icon, String key) {
        return new MenuItem(Icon.of(icon), messages.format("gui.admin.region.control." + key),
                List.of(messages.format("gui.admin.region.control." + key + "-lore")));
    }

    private static String sessionLine(Messages messages, GroupRegion region, GroupStatus status) {
        if (region.silent()) {
            return messages.format("gui.admin.region.session-silent");
        }
        if (!status.sessionActive()) {
            return messages.format("gui.admin.region.session-idle");
        }
        return messages.format("gui.admin.region.session-active",
                "song", status.currentSong() == null ? "-" : status.currentSong(),
                "players", String.valueOf(status.participantCount()));
    }

    static String modeLabel(Messages messages, GroupPlaybackMode mode) {
        return messages.format(mode == GroupPlaybackMode.ON_ENTRY
                ? "gui.admin.mode.on-entry" : "gui.admin.mode.sync");
    }

    private static String playlistLabel(Messages messages, String playlist) {
        return playlist == null ? messages.format("gui.admin.none") : playlist;
    }

    private static String originLabel(Messages messages, com.tofemusic.modules.group.DefaultMusicResolver.Origin origin) {
        return messages.format("gui.admin.origin." + origin.name().toLowerCase(Locale.ROOT));
    }

    private static String sourceLabel(Messages messages, PlayerMusicSourceState.Kind kind) {
        return messages.format("gui.admin.source." + kind.name().toLowerCase(Locale.ROOT));
    }

    private static String targetLabel(Messages messages, AdminSnapshot s, AdminState.Target target) {
        return switch (target) {
            case AdminState.RegionTarget(var region) -> messages.format("gui.admin.picker.target-region", "name", region);
            case AdminState.WorldTarget(var id, var name) -> messages.format("gui.admin.picker.target-world", "name", name);
            case AdminState.GlobalTarget() -> messages.format("gui.admin.picker.target-global");
            case null -> "-";
        };
    }

    private static String currentAssignment(AdminSnapshot s, AdminState.Target target) {
        return switch (target) {
            case AdminState.RegionTarget(var region) -> {
                GroupRegion found = s.region(region);
                yield found == null ? null : found.playlist();
            }
            case AdminState.WorldTarget(var id, var name) -> s.assignment().forWorld(id).orElse(null);
            case AdminState.GlobalTarget() -> s.assignment().global().orElse(null);
            case null -> null;
        };
    }

    private static List<Integer> indices(int count) {
        List<Integer> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(i);
        }
        return list;
    }

    /** Column offsets (0-8) for up to three cards centred in one row with a gap. */
    private static int[] centered(int count) {
        return switch (count) {
            case 1 -> new int[]{4};
            case 2 -> new int[]{3, 5};
            default -> new int[]{2, 4, 6};
        };
    }

    private static String formatSeconds(double seconds) {
        long total = Math.max(0L, Math.round(seconds));
        return total / 60 + ":" + (total % 60 < 10 ? "0" : "") + total % 60;
    }

    /** {@code BLAZE_ROD} -> {@code Blaze Rod}. */
    static String prettyMaterial(String material) {
        if (material == null || material.isBlank()) {
            return "-";
        }
        StringBuilder out = new StringBuilder();
        for (String part : material.toLowerCase(Locale.ROOT).split("_")) {
            if (part.isEmpty()) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append(' ');
            }
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }
}
