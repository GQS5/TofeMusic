package com.tofemusic.gui.admin;

import java.util.UUID;

/**
 * Per-session administrator navigation state: which region is open, what the
 * playlist picker assigns to, and which region is awaiting delete
 * confirmation. Only touched on the admin's entity thread.
 */
public final class AdminState {

    /** What the playlist picker assigns the chosen playlist to. */
    public sealed interface Target permits RegionTarget, GlobalTarget, WorldTarget {
    }

    public record RegionTarget(String region) implements Target {
    }

    public record GlobalTarget() implements Target {
    }

    public record WorldTarget(UUID worldId, String worldName) implements Target {
    }

    private String region;
    private Target pickerTarget;
    private String pendingDelete;

    public String region() {
        return region;
    }

    public void setRegion(String region) {
        this.region = region;
    }

    public Target pickerTarget() {
        return pickerTarget;
    }

    public void setPickerTarget(Target pickerTarget) {
        this.pickerTarget = pickerTarget;
    }

    public String pendingDelete() {
        return pendingDelete;
    }

    public void setPendingDelete(String pendingDelete) {
        this.pendingDelete = pendingDelete;
    }

    public void clear() {
        region = null;
        pickerTarget = null;
        pendingDelete = null;
    }
}
