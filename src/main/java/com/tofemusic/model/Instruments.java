package com.tofemusic.model;

import java.util.Map;

public final class Instruments {

    private static final Map<Integer, String> VANILLA_NAMES = Map.ofEntries(
            Map.entry(0, "Harp"),
            Map.entry(1, "Bass"),
            Map.entry(2, "Bass Drum"),
            Map.entry(3, "Snare Drum"),
            Map.entry(4, "Click"),
            Map.entry(5, "Guitar"),
            Map.entry(6, "Flute"),
            Map.entry(7, "Bell"),
            Map.entry(8, "Chime"),
            Map.entry(9, "Xylophone"),
            Map.entry(10, "Iron Xylophone"),
            Map.entry(11, "Cow Bell"),
            Map.entry(12, "Didgeridoo"),
            Map.entry(13, "Bit"),
            Map.entry(14, "Banjo"),
            Map.entry(15, "Pling"));

    private Instruments() {
    }

    public static String nameOf(int id) {
        return VANILLA_NAMES.getOrDefault(id, "Custom");
    }
}
