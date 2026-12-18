package com.tofemusic.core.command;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The pure diff between the commands currently on the server and the desired set. */
public record CommandSyncPlan(List<String> added, List<String> removed, List<String> kept) {

    public CommandSyncPlan {
        added = added == null ? List.of() : List.copyOf(added);
        removed = removed == null ? List.of() : List.copyOf(removed);
        kept = kept == null ? List.of() : List.copyOf(kept);
    }

    public static CommandSyncPlan between(Collection<String> current, Collection<String> desired) {
        Set<String> currentSet = new HashSet<>(current == null ? List.of() : current);
        Set<String> desiredSet = new HashSet<>(desired == null ? List.of() : desired);
        List<String> added = new ArrayList<>();
        List<String> kept = new ArrayList<>();
        for (String name : desiredSet) {
            if (currentSet.contains(name)) {
                kept.add(name);
            } else {
                added.add(name);
            }
        }
        List<String> removed = new ArrayList<>();
        for (String name : currentSet) {
            if (!desiredSet.contains(name)) {
                removed.add(name);
            }
        }
        added.sort(String::compareTo);
        removed.sort(String::compareTo);
        kept.sort(String::compareTo);
        return new CommandSyncPlan(added, removed, kept);
    }

    public boolean hasChanges() {
        return !added.isEmpty() || !removed.isEmpty();
    }
}
