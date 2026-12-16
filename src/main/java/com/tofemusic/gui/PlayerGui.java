package com.tofemusic.gui;

import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.TransportContext;
import com.tofemusic.gui.menu.ViewStack;
import com.tofemusic.gui.view.SettingsCategory;
import com.tofemusic.gui.view.StatsData;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

public final class PlayerGui {

    private final UUID playerId;
    private final ViewStack stack;
    private String viewId;
    private int page;
    private final AtomicLong renderToken = new AtomicLong();
    private Inventory inventory;
    private Inventory renderedInventory;
    private MenuPage currentPage;
    private String searchQuery;
    private boolean favoritesOnly;
    private String playlistName;
    private boolean editorCreateMode;
    private List<String> playlistSelection = new ArrayList<>();
    private List<String> playlistSongs = new ArrayList<>();
    private PendingConfirm pendingConfirm;
    private StatsData statsData;
    private SettingsCategory settingsCategory;
    private volatile TransportContext transport = TransportContext.idle();

    /** The kind of destructive/save action a Confirm dialog will execute. */
    public enum ConfirmKind { DELETE_PLAYLIST, CLEAR_PLAYLIST, SAVE_PLAYLIST }

    /** What the open Confirm view will execute on confirm, plus its presentation. */
    public record PendingConfirm(ConfirmKind kind, String playlistName, int songCount, boolean createMode) {
    }

    public PlayerGui(Player player) {
        this.playerId = player.getUniqueId();
        this.stack = new ViewStack();
        this.page = 1;
    }

    public UUID playerId() {
        return playerId;
    }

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
        return token == renderToken.get();
    }

    public Inventory inventory() {
        return inventory;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    /**
     * The inventory the current {@link #currentPage()} was last rendered into.
     * Partial refresh is only safe against this exact inventory; a brand-new
     * inventory (search re-open) must be fully rendered.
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

    public String searchQuery() {
        return searchQuery;
    }

    public void setSearchQuery(String searchQuery) {
        this.searchQuery = searchQuery;
    }

    /** True while the Songs menu is showing only the player's favorites. */
    public boolean favoritesOnly() {
        return favoritesOnly;
    }

    public void setFavoritesOnly(boolean favoritesOnly) {
        this.favoritesOnly = favoritesOnly;
    }

    /** The playlist the Playlist view / editor is currently showing. */
    public String playlistName() {
        return playlistName;
    }

    public void setPlaylistName(String playlistName) {
        this.playlistName = playlistName;
    }

    /** True while the editor is building a brand-new playlist (create wizard). */
    public boolean editorCreateMode() {
        return editorCreateMode;
    }

    public void setEditorCreateMode(boolean editorCreateMode) {
        this.editorCreateMode = editorCreateMode;
    }

    /** The editor's ordered song selection; selection order is the playlist order. */
    public List<String> playlistSelection() {
        return playlistSelection;
    }

    public void setPlaylistSelection(List<String> playlistSelection) {
        this.playlistSelection = playlistSelection == null
                ? new ArrayList<>()
                : new ArrayList<>(playlistSelection);
    }

    /** The playlist's stored songs when the editor opened (for the name/count context). */
    public List<String> playlistSongs() {
        return playlistSongs;
    }

    public void setPlaylistSongs(List<String> playlistSongs) {
        this.playlistSongs = playlistSongs == null
                ? new ArrayList<>()
                : new ArrayList<>(playlistSongs);
    }

    public PendingConfirm pendingConfirm() {
        return pendingConfirm;
    }

    public void setPendingConfirm(PendingConfirm pendingConfirm) {
        this.pendingConfirm = pendingConfirm;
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

    /** The Settings category currently open, if any. */
    public SettingsCategory settingsCategory() {
        return settingsCategory;
    }

    public void setSettingsCategory(SettingsCategory settingsCategory) {
        this.settingsCategory = settingsCategory;
    }

    /**
     * The latest live transport snapshot; every page render bakes it into the
     * player bar. Updated by the controller's transport refresher (playback /
     * playlist events and the 1 Hz ticker) so the bar always reflects reality.
     */
    public TransportContext transport() {
        return transport;
    }

    public void setTransport(TransportContext transport) {
        this.transport = transport == null ? TransportContext.idle() : transport;
    }

    /**
     * Drops every piece of per-player transient state so the closed session
     * releases its references (data snapshots, selections, pending confirm)
     * and can never leak into a later session. A fresh {@code PlayerGui} is
     * created on the next open anyway; this makes the close path explicit.
     */
    public void reset() {
        stack.clear();
        viewId = null;
        page = 1;
        inventory = null;
        renderedInventory = null;
        currentPage = null;
        searchQuery = null;
        favoritesOnly = false;
        playlistName = null;
        editorCreateMode = false;
        playlistSelection = new ArrayList<>();
        playlistSongs = new ArrayList<>();
        pendingConfirm = null;
        statsData = null;
        settingsCategory = null;
        transport = TransportContext.idle();
    }
}
