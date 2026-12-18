package com.tofemusic.modules.group;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-administrator cuboid selection state. Nothing here is persistent region
 * data: a selection only becomes a region when the administrator creates one.
 * The two corners must belong to the same world, and the resulting box is
 * normalized and size-checked.
 */
public final class GroupRegionSelection {

    /** Result of evaluating one administrator's selection. */
    public sealed interface Outcome permits Ready, Incomplete, Invalid {
    }

    /** Both corners are set, share a world and the box is within limits. */
    public record Ready(UUID worldId, RegionBounds bounds) implements Outcome {
    }

    /** One (or both) corners are missing. */
    public record Incomplete(String missing) implements Outcome {
    }

    /** Both corners exist but cannot form a region. */
    public record Invalid(String reason) implements Outcome {
    }

    private record Point(UUID worldId, int x, int y, int z) {
    }

    private final Map<UUID, Point> pos1 = new ConcurrentHashMap<>();
    private final Map<UUID, Point> pos2 = new ConcurrentHashMap<>();
    private final long maxVolume;

    public GroupRegionSelection(long maxVolume) {
        this.maxVolume = Math.max(1, maxVolume);
    }

    public void setPos1(UUID admin, UUID worldId, int x, int y, int z) {
        pos1.put(admin, new Point(worldId, x, y, z));
    }

    public void setPos2(UUID admin, UUID worldId, int x, int y, int z) {
        pos2.put(admin, new Point(worldId, x, y, z));
    }

    public boolean hasPos1(UUID admin) {
        return pos1.containsKey(admin);
    }

    public boolean hasPos2(UUID admin) {
        return pos2.containsKey(admin);
    }

    public Optional<UUID> world(UUID admin) {
        Point point = pos1.get(admin);
        if (point == null) {
            point = pos2.get(admin);
        }
        return point == null ? Optional.empty() : Optional.of(point.worldId());
    }

    public void clear(UUID admin) {
        pos1.remove(admin);
        pos2.remove(admin);
    }

    public Outcome evaluate(UUID admin) {
        Point first = pos1.get(admin);
        Point second = pos2.get(admin);
        if (first == null && second == null) {
            return new Incomplete("position 1 and position 2");
        }
        if (first == null) {
            return new Incomplete("position 1");
        }
        if (second == null) {
            return new Incomplete("position 2");
        }
        if (!first.worldId().equals(second.worldId())) {
            return new Invalid("the two corners are in different worlds");
        }
        RegionBounds bounds = RegionBounds.between(first.x(), first.y(), first.z(),
                second.x(), second.y(), second.z());
        if (bounds.volume() > maxVolume) {
            return new Invalid("the selection is too large: " + bounds.volume()
                    + " blocks (max " + maxVolume + ")");
        }
        return new Ready(first.worldId(), bounds);
    }

    /** Short human-readable selection feedback. */
    public String describe(UUID admin) {
        Point first = pos1.get(admin);
        Point second = pos2.get(admin);
        StringBuilder text = new StringBuilder("pos1=");
        text.append(first == null ? "-" : first.x() + "," + first.y() + "," + first.z());
        text.append(" pos2=");
        text.append(second == null ? "-" : second.x() + "," + second.y() + "," + second.z());
        Outcome outcome = evaluate(admin);
        if (outcome instanceof Ready ready) {
            text.append(" -> ").append(ready.bounds().describe());
        } else if (outcome instanceof Invalid invalid) {
            text.append(" -> ").append(invalid.reason());
        }
        return text.toString();
    }
}
