package com.tofemusic.core.mode;

import com.tofemusic.core.module.ModuleId;

/** The two music modes. Exactly one is active at a time. */
public enum MusicMode {

    INDIVIDUAL,
    GROUP;

    public ModuleId moduleId() {
        return ModuleId.core(name().toLowerCase(java.util.Locale.ROOT));
    }
}
