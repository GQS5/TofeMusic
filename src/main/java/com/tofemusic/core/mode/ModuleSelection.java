package com.tofemusic.core.mode;

import com.tofemusic.core.config.CoreConfig;
import com.tofemusic.core.config.ModuleConfigurationException;

import java.util.List;

/**
 * Chooses the music mode from configuration. The choice is explicit: exactly
 * one of Individual or Group must be enabled. Nothing is picked silently and
 * neither is disabled for the operator.
 */
public final class ModuleSelection {

    private ModuleSelection() {
    }

    public static MusicMode select(CoreConfig config) throws ModuleConfigurationException {
        return select(config.individualEnabled(), config.groupEnabled());
    }

    public static MusicMode select(boolean individualEnabled, boolean groupEnabled)
            throws ModuleConfigurationException {
        if (individualEnabled && groupEnabled) {
            throw new ModuleConfigurationException(
                    "Configuration error: both music modes are enabled. Set exactly one of "
                            + "modules.individual.enabled or modules.group.enabled to true.");
        }
        if (!individualEnabled && !groupEnabled) {
            throw new ModuleConfigurationException(
                    "Configuration error: no music mode is enabled. Set exactly one of "
                            + "modules.individual.enabled or modules.group.enabled to true.");
        }
        return individualEnabled ? MusicMode.INDIVIDUAL : MusicMode.GROUP;
    }

    /** The mode module ids involved in the exclusivity rule. */
    public static List<MusicMode> modes() {
        return List.of(MusicMode.values());
    }
}
