package com.tofemusic.gui;

import com.tofemusic.gui.admin.AdminState;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.TransportContext;
import com.tofemusic.gui.menu.ViewStack;
import com.tofemusic.gui.view.NowPlayingData;
import com.tofemusic.gui.view.SettingsCategory;
import com.tofemusic.gui.view.StatsData;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * One GUI session: a single open TofeMusic inventory for one player, from
 * open to close. It is the unit of identity for every asynchronous result:
 *
 * <ul>
 *   <li>{@link #sessionId()} is unique per session (never reused), and its
 *       {@link GuiHolder} ties the inventory to this exact object;</li>
 *   <li>{@link #dispose()} ends it exactly once; every callback checks
 *       {@link #isDisposed()} (via the registry) before touching it;</li>
 *   <li>the render token rejects content renders started for a screen the
 *       player already left; the bar sequence rejects out-of-order live reads;</li>
 *   <li>the action latch stops a second mutating action while one is in flight.</li>
 * </ul>
 *
 * <p>All mutable state is only touched on the owning player's entity thread;
 * the identity fields are atomics so other threads can check them.</p>
 */
public final class PlayerGui {

    private static final AtomicLong SESSION_IDS = new AtomicLong();

    private final UUID playerId;
    private final long sessionId;
    private final GuiKind kind;
    private final GuiHolder holder;
    private final ViewStack stack;
    private final AtomicBoolean disposed = new AtomicBoolean();
    private final AtomicBoolean actionInFlight = new AtomicBoolean();
    private final AtomicLong renderToken = new AtomicLong();
    private final AtomicLong barSequence = new AtomicLong();
    private final AdminState adminState = new AdminState();
    private String viewId;
    private int page;
    private Inventory inventory;
    private Inventory renderedInventory;
    private MenuPage currentPage;
    private boolean favoritesOnly;
    private StatsData statsData;
    private NowPlayingData nowPlayingData;
    private SettingsCategory settingsCategory;
    private long lastActionAt;
    private volatile TransportContext transport = TransportContext.idle();

    public PlayerGui(Player player) {
        this(player, GuiKind.PLAYER);
    }

    public PlayerGui(Player player, GuiKind kind) {
        this.playerId = player.getUniqueId();
        this.sessionId = SESSION_IDS.incrementAndGet();
        this.kind = kind == null ? GuiKind.PLAYER : kind;
        this.holder = new GuiHolder(this);
        this.stack = new ViewStack();
        this.page = 1;
    }

    public UUID playerId() {
        return playerId;
    }

    /** Unique, never-reused id of this session. */
    public long sessionId() {
        return sessionId;
    }

    public GuiKind kind() {
        return kind;
    }

    /** The inventory holder that identifies this session's inventory. */
    public GuiHolder holder() {
        return holder;
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    /**
     * Ends the session. Returns true only for the call that actually disposed
     * it, so cleanup runs exactly once however many close paths race.
     */
    public boolean dispose() {
        if (!disposed.compareAndSet(false, true)) {
            return false;
        }
        renderToken.incrementAndGet();
        barSequence.incrementAndGet();
        reset();
        return true;
    }

    public boolean isDisposed() {
        return disposed.get();
    }

    /**
     * Starts a mutating action. Returns false while another one is still in
     * flight, so a double click can never send the same request twice.
     */
    public boolean tryBeginAction() {
        return !isDisposed() && actionInFlight.compareAndSet(false, true);
    }

    public void endAction() {
        actionInFlight.set(false);
    }

    public boolean actionInFlight() {
        return actionInFlight.get();
    }

    /**
     * Click debounce: true when at least {@code cooldownMillis} passed since the
     * last accepted click (and records this one).
     */
    public boolean acceptClick(long now, long cooldownMillis) {
        if (lastActionAt != 0 && now - lastActionAt < cooldownMillis) {
            return false;
        }
        lastActionAt = now;
        return true;
    }

    // ------------------------------------------------------------------
    // Navigation and rendering state
    // ------------------------------------------------------------------

    public ViewStack stack() {
        return stack;
    }

    public String view() {
        return viewId;
    }

    public void setView(String viewId) {
        this.viewId = viewId;
    }

    public int page() {
        return page;
    }

    public void setPage(int page) {
        this.page = Math.max(1, page);
    }

    public long renderToken() {
        return renderToken.get();
    }

    public long invalidateRender() {
        return renderToken.incrementAndGet();
    }

    public boolean matchesToken(long token) {
        return !isDisposed() && token == renderToken.get();
    }

    /** Starts a live bar/progress read; only the newest read may apply. */
    public long nextBarSequence() {
        return barSequence.incrementAndGet();
    }

    public boolean isLatestBar(long sequence) {
        return !isDisposed() && sequence == barSequence.get();
    }

    public Inventory inventory() {
        return inventory;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
        holder.attach(inventory);
    }

    /**
     * The inventory the current {@link #currentPage()} was last rendered into.
     * Partial refresh is only safe against this exact inventory; a brand-new
     * inventory must be fully rendered.
     */
    public Inventory renderedInventory() {
        return renderedInventory;
    }

    public void setRenderedInventory(Inventory renderedInventory) {
        this.renderedInventory = renderedInventory;
    }

    public MenuPage currentPage() {
        return currentPage;
    }

    public void setCurrentPage(MenuPage currentPage) {
        this.currentPage = currentPage;
    }

    /** True while the Songs menu is showing only the player's favorites. */
    public boolean favoritesOnly() {
        return favoritesOnly;
    }

    public void setFavoritesOnly(boolean favoritesOnly) {
        this.favoritesOnly = favoritesOnly;
    }

    /**
     * The last {@link StatsData} rendered for the Statistics menu; the global
     * ticker rebuilds it with fresh live playback values when the view is open.
     */
    public StatsData statsData() {
        return statsData;
    }

    public void setStatsData(StatsData statsData) {
        this.statsData = statsData;
    }

    /** The last player-screen snapshot; the live refresh only updates its live fields. */
    public NowPlayingData nowPlayingData() {
        return nowPlayingData;
    }

    public void setNowPlayingData(NowPlayingData nowPlayingData) {
        this.nowPlayingData = nowPlayingData;
    }

    /** The Settings category currently open, if any. */
    public SettingsCategory settingsCategory() {
        return settingsCategory;
    }

    public void setSettingsCategory(SettingsCategory settingsCategory) {
        this.settingsCategory = settingsCategory;
    }

    /** Administrator navigation state (selected region, picker target, pending delete). */
    public AdminState adminState() {
        return adminState;
    }

    /**
     * The latest live transport snapshot; every page render bakes it into the
     * player bar. Updated by the controller's transport refresher (playback
     * events and the 1 Hz ticker) so the bar always reflects reality.
     */
    public TransportContext transport() {
        return transport;
    }

    public void setTransport(TransportContext transport) {
        this.transport = transport == null ? TransportContext.idle() : transport;
    }

    /**
     * Drops every piece of per-player transient state so the closed session
     * releases its references (data snapshots, mode flags) and can never leak
     * into a later session. A fresh {@code PlayerGui} is created on the next
     * open anyway; this makes the close path explicit.
     */
    public void reset() {
        stack.clear();
        viewId = null;
        page = 1;
        inventory = null;
        holder.attach(null);
        renderedInventory = null;
        currentPage = null;
        favoritesOnly = false;
        statsData = null;
        nowPlayingData = null;
        settingsCategory = null;
        adminState.clear();
        actionInFlight.set(false);
        transport = TransportContext.idle();
    }
}
