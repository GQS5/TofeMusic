package com.tofemusic.gui.admin;

import com.tofemusic.modules.group.DefaultMusicAssignment;
import com.tofemusic.modules.group.DefaultMusicConfig;
import com.tofemusic.modules.group.DefaultMusicResolver;
import com.tofemusic.modules.group.GroupRegion;
import com.tofemusic.modules.group.GroupRegionSelection;
import com.tofemusic.modules.group.GroupStatus;
import com.tofemusic.modules.group.PlayerMusicSourceState;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Immutable read of everything an admin screen shows, built on the admin's
 * entity thread from the in-memory queries of {@code GroupPlaybackService},
 * {@code DefaultMusicService} and {@code GroupRegionSelection}. The views are
 * pure functions of this snapshot.
 *
 * @param groupAvailable   the Group module (and its services) is enabled
 * @param canRegions       the admin may manage Music Disco regions
 * @param canDefault       the admin may manage Default Music
 * @param regions          every region, sorted by name
 * @param statuses         live status per region name
 * @param participantNames display names of online participants, by UUID
 * @param worlds           loaded worlds (id and display name)
 * @param selectedRegion   region open on the detail screen, if any
 * @param selection        the admin's corner selection
 * @param selectionItem    configured selection tool material name
 * @param assignment       default playlist assignments
 * @param config           default fade and repeat
 * @param resolution       which default applies in the admin's own world
 * @param adminWorld       the admin's world
 * @param adminSource      the admin's own current music source, if tracked
 * @param playlists        shared playlist names, sorted
 * @param pickerTarget     what the playlist picker assigns to
 * @param pendingDelete    region awaiting delete confirmation
 */
public record AdminSnapshot(boolean groupAvailable, boolean canRegions, boolean canDefault,
                            List<GroupRegion> regions, Map<String, GroupStatus> statuses,
                            Map<UUID, String> participantNames, List<WorldEntry> worlds,
                            String selectedRegion, SelectionInfo selection, String selectionItem,
                            DefaultMusicAssignment assignment, DefaultMusicConfig config,
                            DefaultMusicResolver.Resolution resolution, WorldEntry adminWorld,
                            PlayerMusicSourceState adminSource, List<String> playlists,
                            AdminState.Target pickerTarget, String pendingDelete) {

    public AdminSnapshot {
        regions = regions == null ? List.of() : List.copyOf(regions);
        statuses = statuses == null ? Map.of() : Map.copyOf(statuses);
        participantNames = participantNames == null ? Map.of() : Map.copyOf(participantNames);
        worlds = worlds == null ? List.of() : List.copyOf(worlds);
        playlists = playlists == null ? List.of() : List.copyOf(playlists);
        assignment = assignment == null ? DefaultMusicAssignment.empty() : assignment;
        config = config == null ? DefaultMusicConfig.defaults() : config;
        resolution = resolution == null ? DefaultMusicResolver.Resolution.none() : resolution;
        selection = selection == null ? SelectionInfo.none() : selection;
    }

    /** A loaded world. */
    public record WorldEntry(UUID id, String name) {
    }

    /** The admin's corner selection, as the existing selection model reports it. */
    public record SelectionInfo(boolean pos1, boolean pos2, String description,
                                GroupRegionSelection.Outcome outcome) {

        public static SelectionInfo none() {
            return new SelectionInfo(false, false, "",
                    new GroupRegionSelection.Incomplete("position 1 and position 2"));
        }

        public boolean ready() {
            return outcome instanceof GroupRegionSelection.Ready;
        }
    }

    public GroupRegion region(String name) {
        if (name == null) {
            return null;
        }
        for (GroupRegion region : regions) {
            if (region.name().equals(name)) {
                return region;
            }
        }
        return null;
    }

    public String worldName(UUID worldId) {
        for (WorldEntry world : worlds) {
            if (world.id().equals(worldId)) {
                return world.name();
            }
        }
        return worldId == null ? "-" : worldId.toString();
    }

    public long activeSessions() {
        return statuses.values().stream().filter(GroupStatus::sessionActive).count();
    }
}
