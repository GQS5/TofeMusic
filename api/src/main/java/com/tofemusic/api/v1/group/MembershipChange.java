package com.tofemusic.api.v1.group;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A player entered, left or moved between regions. Immutable.
 *
 * @param playerId       the player
 * @param previousRegion the region they were in, or null
 * @param currentRegion  the region they are in now, or null (outside every
 *                       region, or they left the server)
 * @param quit           true when the change happened because the player left the server
 * @since 1.0
 */
public record MembershipChange(UUID playerId, String previousRegion, String currentRegion,
                               boolean quit) {

    public MembershipChange {
        Objects.requireNonNull(playerId, "playerId");
    }

    public Optional<String> previous() {
        return Optional.ofNullable(previousRegion);
    }

    public Optional<String> current() {
        return Optional.ofNullable(currentRegion);
    }

    public boolean entered(String region) {
        return region != null && region.equals(currentRegion) && !region.equals(previousRegion);
    }

    public boolean left(String region) {
        return region != null && region.equals(previousRegion) && !region.equals(currentRegion);
    }
}
