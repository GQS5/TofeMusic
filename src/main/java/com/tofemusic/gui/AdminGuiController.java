package com.tofemusic.gui;

import com.tofemusic.gui.admin.AdminMenus;
import com.tofemusic.gui.admin.AdminSnapshot;
import com.tofemusic.gui.admin.AdminState;
import com.tofemusic.gui.menu.AdminOp;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.render.InventoryRenderer;
import com.tofemusic.messages.Messages;
import com.tofemusic.modules.group.DefaultMusicConfig;
import com.tofemusic.modules.group.DefaultMusicResult;
import com.tofemusic.modules.group.DefaultMusicService;
import com.tofemusic.modules.group.GroupPlaybackMode;
import com.tofemusic.modules.group.GroupPlaybackService;
import com.tofemusic.modules.group.GroupRegion;
import com.tofemusic.modules.group.GroupRegionSelection;
import com.tofemusic.modules.group.GroupResult;
import com.tofemusic.modules.group.GroupStatus;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.platform.PlatformScheduler;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Executes administrator GUI actions: Music Disco regions and Default Music.
 *
 * <h2>Service boundary</h2>
 * Every change goes through {@link GroupPlaybackService} or
 * {@link DefaultMusicService}; region creation uses the published
 * {@link GroupRegionSelection} (the same selection the command and the
 * selection item use) and the service's own validation. Nothing here touches
 * region managers, sessions or the engine.
 *
 * <h2>Authorization</h2>
 * Opening needs {@link #PERMISSION} plus {@code tofemusic.disco} or
 * {@code tofemusic.default}; every screen and every action re-checks the
 * specific permission, so a permission removed while the menu is open takes
 * effect on the next click.
 *
 * <h2>Threading</h2>
 * Reads are in-memory service queries done on the admin's entity thread.
 * Mutations complete on the storage thread; their results are re-dispatched to
 * the entity thread and ignored when the session was closed or replaced.
 */
final class AdminGuiController {

    /** Opens the administrator GUI (granted by {@code tofemusic.admin}). */
    static final String PERMISSION = "tofemusic.gui.admin";
    static final String REGIONS_PERMISSION = "tofemusic.disco";
    static final String DEFAULT_PERMISSION = "tofemusic.default";
    static final long FADE_STEP_MILLIS = 500L;

    private final Messages messages;
    private final InventoryRenderer renderer;
    private final GuiServices services;
    private final PlatformScheduler platform;
    private final Supplier<List<String>> playlists;
    private final String selectionItem;

    AdminGuiController(Messages messages, InventoryRenderer renderer, GuiServices services,
                       PlatformScheduler platform, Supplier<List<String>> playlists, String selectionItem) {
        this.messages = messages;
        this.renderer = renderer;
        this.services = services;
        this.platform = platform;
        this.playlists = playlists == null ? List::of : playlists;
        this.selectionItem = selectionItem;
    }

    static boolean mayOpen(Player player) {
        return player.hasPermission(PERMISSION)
                && (player.hasPermission(REGIONS_PERMISSION) || player.hasPermission(DEFAULT_PERMISSION));
    }

    static boolean mayView(Player player, String viewId) {
        if (!mayOpen(player)) {
            return false;
        }
        if (AdminMenus.needsRegions(viewId)) {
            return player.hasPermission(REGIONS_PERMISSION);
        }
        if (AdminMenus.needsDefault(viewId)) {
            return player.hasPermission(DEFAULT_PERMISSION);
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Open / render
    // ------------------------------------------------------------------

    void open(Player player, PlayerGui gui) {
        gui.stack().clear();
        gui.stack().push(AdminMenus.HOME);
        gui.setView(AdminMenus.HOME);
        gui.setPage(1);
        MenuPage page = AdminMenus.render(messages, AdminMenus.HOME, 1, snapshot(player, gui));
        gui.setCurrentPage(page);
        String title = Messages.colorize(messages.format("gui.admin.title"));
        Inventory inv = player.getServer().createInventory(gui.holder(), Slots.SIZE, title);
        gui.setInventory(inv);
        renderer.render(inv, page);
        gui.setRenderedInventory(inv);
        player.openInventory(inv);
    }

    /** Re-renders the open screen from fresh in-memory state; writes only changed slots. */
    void render(Player player, PlayerGui gui) {
        if (gui.isDisposed() || gui.view() == null) {
            return;
        }
        MenuPage previous = gui.currentPage();
        MenuPage page = AdminMenus.render(messages, gui.view(), gui.page(), snapshot(player, gui));
        gui.setPage(page.page());
        gui.setCurrentPage(page);
        Inventory inv = gui.inventory();
        if (inv == null) {
            return;
        }
        if (gui.renderedInventory() == inv) {
            renderer.renderDiff(inv, previous, page);
        } else {
            renderer.render(inv, page);
            gui.setRenderedInventory(inv);
        }
    }

    /** Ticker refresh: live screens (lists, region status, selection, defaults) only. */
    void refreshLive(Player player, PlayerGui gui) {
        String view = gui.view();
        if (view == null || AdminMenus.PLAYLISTS.equals(view) || AdminMenus.CONFIRM.equals(view)) {
            return;
        }
        if (!mayView(player, view)) {
            player.closeInventory();
            return;
        }
        render(player, gui);
    }

    private void navigate(Player player, PlayerGui gui, String viewId) {
        if (!mayView(player, viewId)) {
            player.sendMessage(messages.prefixed("errors.no-permission", "permission", permissionFor(viewId)));
            return;
        }
        if (!viewId.equals(gui.stack().peek()) && !gui.stack().push(viewId)) {
            return;
        }
        gui.setView(viewId);
        gui.setPage(1);
        render(player, gui);
    }

    private void back(Player player, PlayerGui gui) {
        if (gui.stack().depth() <= 1) {
            player.closeInventory();
            return;
        }
        gui.stack().pop();
        String parent = gui.stack().peek();
        if (parent == null) {
            player.closeInventory();
            return;
        }
        gui.setView(parent);
        gui.setPage(1);
        render(player, gui);
    }

    /** Leaves {@code count} screens at once (picker/confirm completion), never past the root. */
    private void popTo(Player player, PlayerGui gui, String viewId) {
        while (gui.stack().depth() > 1 && !viewId.equals(gui.stack().peek())) {
            gui.stack().pop();
        }
        if (!viewId.equals(gui.stack().peek())) {
            gui.stack().push(viewId);
        }
        gui.setView(viewId);
        gui.setPage(1);
        render(player, gui);
    }

    // ------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------

    void handle(Player player, PlayerGui gui, MenuAction action) {
        if (!mayOpen(player)) {
            player.sendMessage(messages.prefixed("errors.no-permission", "permission", PERMISSION));
            player.closeInventory();
            return;
        }
        switch (action) {
            case MenuAction.Open(var viewId) -> navigate(player, gui, viewId);
            case MenuAction.Back() -> back(player, gui);
            case MenuAction.NextPage() -> {
                gui.setPage(gui.page() + 1);
                render(player, gui);
            }
            case MenuAction.PreviousPage() -> {
                gui.setPage(Math.max(1, gui.page() - 1));
                render(player, gui);
            }
            case MenuAction.Refresh() -> render(player, gui);
            case MenuAction.Inform(var key) -> player.sendMessage(messages.prefixed(key));
            case MenuAction.AdminOpenRegion(var region) -> {
                gui.adminState().setRegion(region);
                navigate(player, gui, AdminMenus.REGION);
            }
            case MenuAction.AdminRegionOp(var region, var op) -> regionOp(player, gui, region, op);
            case MenuAction.AdminConfirm(var confirmed) -> confirmDelete(player, gui, confirmed);
            case MenuAction.AdminPickPlaylist(var playlist) -> pickPlaylist(player, gui, playlist);
            case MenuAction.AdminChooseTarget(var target) -> chooseTarget(player, gui, target);
            case MenuAction.AdminDefaultOp(var op) -> defaultOp(player, gui, op);
            case MenuAction.AdminSelectionOp(var op) -> selectionOp(player, gui, op);
            default -> {
                // Player actions never reach the admin controller.
            }
        }
    }

    private void regionOp(Player player, PlayerGui gui, String name, AdminOp op) {
        if (!requireRegions(player)) {
            return;
        }
        Optional<GroupPlaybackService> group = services.group();
        if (group.isEmpty()) {
            unavailable(player);
            return;
        }
        GroupPlaybackService api = group.get();
        Optional<GroupRegion> region = api.region(name);
        if (region.isEmpty()) {
            player.sendMessage(messages.prefixed("group.errors.region-not-found", "value", name));
            popTo(player, gui, AdminMenus.REGIONS);
            return;
        }
        GroupRegion current = region.get();
        switch (op) {
            case START -> mutate(player, gui, () -> api.start(name), this::groupFeedback, null);
            case STOP -> mutate(player, gui, () -> api.stop(name), this::groupFeedback, null);
            case NEXT -> mutate(player, gui, () -> api.next(name), this::groupFeedback, null);
            case PREVIOUS -> mutate(player, gui, () -> api.previous(name), this::groupFeedback, null);
            case CYCLE_MODE -> mutate(player, gui, () -> api.setMode(name,
                    current.mode() == GroupPlaybackMode.SYNC ? GroupPlaybackMode.ON_ENTRY : GroupPlaybackMode.SYNC),
                    this::groupFeedback, null);
            case CYCLE_REPEAT -> mutate(player, gui, () -> api.setRepeat(name, current.repeat().next()),
                    this::groupFeedback, null);
            case TOGGLE_SILENT -> mutate(player, gui, () -> api.setSilent(name, !current.silent()),
                    this::groupFeedback, null);
            case ASSIGN_PLAYLIST -> {
                gui.adminState().setPickerTarget(new AdminState.RegionTarget(name));
                navigate(player, gui, AdminMenus.PLAYLISTS);
            }
            case DELETE -> {
                gui.adminState().setPendingDelete(name);
                navigate(player, gui, AdminMenus.CONFIRM);
            }
            default -> {
            }
        }
    }

    private void confirmDelete(Player player, PlayerGui gui, boolean confirmed) {
        String pending = gui.adminState().pendingDelete();
        if (!confirmed || pending == null) {
            gui.adminState().setPendingDelete(null);
            back(player, gui);
            return;
        }
        if (!requireRegions(player)) {
            return;
        }
        Optional<GroupPlaybackService> group = services.group();
        if (group.isEmpty()) {
            unavailable(player);
            return;
        }
        mutate(player, gui, () -> group.get().deleteRegion(pending), this::groupFeedback, result -> {
            if (result instanceof GroupResult.RegionDeleted) {
                gui.adminState().setPendingDelete(null);
                gui.adminState().setRegion(null);
                popTo(player, gui, AdminMenus.REGIONS);
            }
        });
    }

    private void chooseTarget(Player player, PlayerGui gui, String target) {
        if (!requireDefault(player)) {
            return;
        }
        if (AdminMenus.GLOBAL_TARGET.equals(target)) {
            gui.adminState().setPickerTarget(new AdminState.GlobalTarget());
        } else {
            UUID worldId;
            try {
                worldId = UUID.fromString(target);
            } catch (IllegalArgumentException e) {
                return;
            }
            World world = player.getServer().getWorld(worldId);
            gui.adminState().setPickerTarget(new AdminState.WorldTarget(worldId,
                    world == null ? worldId.toString() : world.getName()));
        }
        navigate(player, gui, AdminMenus.PLAYLISTS);
    }

    private void pickPlaylist(Player player, PlayerGui gui, String playlist) {
        AdminState.Target target = gui.adminState().pickerTarget();
        if (target == null) {
            back(player, gui);
            return;
        }
        switch (target) {
            case AdminState.RegionTarget(var region) -> {
                if (!requireRegions(player)) {
                    return;
                }
                Optional<GroupPlaybackService> group = services.group();
                if (group.isEmpty() || playlist == null) {
                    unavailable(player);
                    return;
                }
                mutate(player, gui, () -> group.get().assignPlaylist(region, playlist), this::groupFeedback,
                        result -> {
                            if (result instanceof GroupResult.RegionSaved) {
                                popTo(player, gui, AdminMenus.REGION);
                            }
                        });
            }
            case AdminState.GlobalTarget() -> defaultMutation(player, gui, service -> playlist == null
                    ? service.clearGlobalPlaylist() : service.setGlobalPlaylist(playlist), true);
            case AdminState.WorldTarget(var worldId, var name) -> defaultMutation(player, gui, service ->
                    playlist == null ? service.clearWorldPlaylist(worldId)
                            : service.setWorldPlaylist(worldId, playlist), true);
        }
    }

    private void defaultOp(Player player, PlayerGui gui, AdminOp op) {
        Optional<DefaultMusicService> defaults = services.defaultMusic();
        if (defaults.isEmpty()) {
            unavailable(player);
            return;
        }
        DefaultMusicConfig config = defaults.get().config();
        switch (op) {
            case FADE_UP -> defaultMutation(player, gui,
                    service -> service.setFadeMillis(Math.min(DefaultMusicConfig.MAX_FADE_MILLIS,
                            config.fadeMillis() + FADE_STEP_MILLIS)), false);
            case FADE_DOWN -> defaultMutation(player, gui,
                    service -> service.setFadeMillis(Math.max(0L, config.fadeMillis() - FADE_STEP_MILLIS)), false);
            case DEFAULT_REPEAT -> defaultMutation(player, gui,
                    service -> service.setRepeat(config.repeat().next()), false);
            default -> {
            }
        }
    }

    private void defaultMutation(Player player, PlayerGui gui,
                                 Function<DefaultMusicService, CompletableFuture<DefaultMusicResult>> call,
                                 boolean returnToDefaults) {
        if (!requireDefault(player)) {
            return;
        }
        Optional<DefaultMusicService> defaults = services.defaultMusic();
        if (defaults.isEmpty()) {
            unavailable(player);
            return;
        }
        mutate(player, gui, () -> call.apply(defaults.get()),
                result -> GuiFeedback.defaults(messages, result),
                result -> {
                    if (returnToDefaults && result instanceof DefaultMusicResult.Applied) {
                        popTo(player, gui, AdminMenus.DEFAULT);
                    }
                });
    }

    private void selectionOp(Player player, PlayerGui gui, AdminOp op) {
        if (!requireRegions(player)) {
            return;
        }
        Optional<GroupRegionSelection> selection = services.selection();
        Optional<GroupPlaybackService> group = services.group();
        if (selection.isEmpty() || group.isEmpty()) {
            unavailable(player);
            return;
        }
        UUID adminId = player.getUniqueId();
        switch (op) {
            case SET_POS1, SET_POS2 -> {
                // Same rule as /music disco pos1|pos2: the targeted block, else the admin's position.
                Block target = player.getTargetBlockExact(8);
                int x = target != null ? target.getX() : player.getLocation().getBlockX();
                int y = target != null ? target.getY() : player.getLocation().getBlockY();
                int z = target != null ? target.getZ() : player.getLocation().getBlockZ();
                UUID world = player.getWorld().getUID();
                boolean first = op == AdminOp.SET_POS1;
                if (first) {
                    selection.get().setPos1(adminId, world, x, y, z);
                } else {
                    selection.get().setPos2(adminId, world, x, y, z);
                }
                player.sendMessage(messages.prefixed(first ? "group.selection.pos1" : "group.selection.pos2",
                        "value", x + "," + y + "," + z));
                render(player, gui);
            }
            case CLEAR_SELECTION -> {
                selection.get().clear(adminId);
                player.sendMessage(messages.prefixed("group.selection.cleared"));
                render(player, gui);
            }
            case CREATE -> {
                GroupRegionSelection.Outcome outcome = selection.get().evaluate(adminId);
                if (!(outcome instanceof GroupRegionSelection.Ready ready)) {
                    player.sendMessage(messages.prefixed("gui.admin.create.not-ready"));
                    render(player, gui);
                    return;
                }
                String name = nextRegionName(group.get().regions());
                mutate(player, gui, () -> group.get().createRegion(name, ready.worldId(), ready.bounds(),
                        GroupPlaybackMode.SYNC, null, RepeatMode.NONE), this::groupFeedback, result -> {
                    if (result instanceof GroupResult.RegionSaved saved) {
                        gui.adminState().setRegion(saved.region().name());
                        popTo(player, gui, AdminMenus.REGIONS);
                        navigate(player, gui, AdminMenus.REGION);
                    }
                });
            }
            default -> {
            }
        }
    }

    /** First free {@code disco-N} name; admins can manage it in the GUI or recreate it by command. */
    static String nextRegionName(List<GroupRegion> regions) {
        Set<String> taken = new HashSet<>();
        for (GroupRegion region : regions) {
            taken.add(region.name());
        }
        int index = 1;
        while (taken.contains("disco-" + index)) {
            index++;
        }
        return "disco-" + index;
    }

    /**
     * Runs one service mutation. A second mutating click while one is in
     * flight is ignored; the result is reported in chat; GUI follow-up only
     * runs for the still-current session.
     */
    private <R> void mutate(Player player, PlayerGui gui, Supplier<CompletableFuture<R>> call,
                            Function<R, String> feedback, Consumer<R> onDone) {
        if (!gui.tryBeginAction()) {
            return;
        }
        CompletableFuture<R> future;
        try {
            future = call.get();
        } catch (RuntimeException e) {
            gui.endAction();
            player.sendMessage(messages.prefixed("errors.internal"));
            return;
        }
        future.whenComplete((result, error) -> platform.runOnEntity(player, () -> {
            gui.endAction();
            if (!player.isOnline()) {
                return;
            }
            player.sendMessage(error != null || result == null
                    ? messages.prefixed("errors.internal") : feedback.apply(result));
            if (gui.isDisposed()) {
                return;
            }
            if (onDone != null && result != null) {
                onDone.accept(result);
            }
            render(player, gui);
        }, gui::endAction));
    }

    private String groupFeedback(GroupResult result) {
        return GuiFeedback.group(messages, result);
    }

    private boolean requireRegions(Player player) {
        if (player.hasPermission(REGIONS_PERMISSION)) {
            return true;
        }
        player.sendMessage(messages.prefixed("errors.no-permission", "permission", REGIONS_PERMISSION));
        return false;
    }

    private boolean requireDefault(Player player) {
        if (player.hasPermission(DEFAULT_PERMISSION)) {
            return true;
        }
        player.sendMessage(messages.prefixed("errors.no-permission", "permission", DEFAULT_PERMISSION));
        return false;
    }

    private void unavailable(Player player) {
        player.sendMessage(messages.prefixed("gui.admin.unavailable"));
    }

    private static String permissionFor(String viewId) {
        if (AdminMenus.needsRegions(viewId)) {
            return REGIONS_PERMISSION;
        }
        if (AdminMenus.needsDefault(viewId)) {
            return DEFAULT_PERMISSION;
        }
        return PERMISSION;
    }

    // ------------------------------------------------------------------
    // Snapshot (in-memory service queries, entity thread)
    // ------------------------------------------------------------------

    AdminSnapshot snapshot(Player player, PlayerGui gui) {
        Optional<GroupPlaybackService> group = services.group();
        Optional<DefaultMusicService> defaults = services.defaultMusic();
        boolean canRegions = player.hasPermission(REGIONS_PERMISSION);
        boolean canDefault = player.hasPermission(DEFAULT_PERMISSION);
        AdminState state = gui.adminState();
        if (group.isEmpty()) {
            return new AdminSnapshot(false, canRegions, canDefault, List.of(), Map.of(), Map.of(), List.of(),
                    null, null, selectionItem, null, null, null, null, null, List.of(),
                    state.pickerTarget(), state.pendingDelete());
        }
        List<GroupRegion> regions = new ArrayList<>(group.get().regions());
        regions.sort(Comparator.comparing(GroupRegion::name));
        Map<String, GroupStatus> statuses = new HashMap<>();
        Map<UUID, String> names = new HashMap<>();
        for (GroupRegion region : regions) {
            group.get().status(region.name()).ifPresent(status -> {
                statuses.put(region.name(), status);
                for (UUID participant : status.participants()) {
                    Player online = player.getServer() == null ? null : player.getServer().getPlayer(participant);
                    if (online != null) {
                        names.put(participant, online.getName());
                    }
                }
            });
        }
        List<AdminSnapshot.WorldEntry> worlds = new ArrayList<>();
        if (player.getServer() != null) {
            for (World world : player.getServer().getWorlds()) {
                worlds.add(new AdminSnapshot.WorldEntry(world.getUID(), world.getName()));
            }
        }
        World own = player.getWorld();
        AdminSnapshot.WorldEntry adminWorld = own == null ? null
                : new AdminSnapshot.WorldEntry(own.getUID(), own.getName());
        AdminSnapshot.SelectionInfo selection = services.selection()
                .map(model -> new AdminSnapshot.SelectionInfo(model.hasPos1(player.getUniqueId()),
                        model.hasPos2(player.getUniqueId()), model.describe(player.getUniqueId()),
                        model.evaluate(player.getUniqueId())))
                .orElse(AdminSnapshot.SelectionInfo.none());
        List<String> playlistNames = new ArrayList<>(playlists.get());
        playlistNames.sort(String.CASE_INSENSITIVE_ORDER);
        return new AdminSnapshot(true, canRegions, canDefault, regions, statuses, names, worlds,
                state.region(), selection, selectionItem,
                defaults.map(DefaultMusicService::assignments).orElse(null),
                defaults.map(DefaultMusicService::config).orElse(null),
                defaults.map(service -> service.resolve(adminWorld == null ? null : adminWorld.id())).orElse(null),
                adminWorld,
                defaults.flatMap(service -> service.currentSource(player.getUniqueId())).orElse(null),
                playlistNames, state.pickerTarget(), state.pendingDelete());
    }
}
