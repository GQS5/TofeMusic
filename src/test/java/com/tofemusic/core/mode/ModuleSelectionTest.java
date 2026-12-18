package com.tofemusic.core.mode;

import com.tofemusic.core.config.CoreConfig;
import com.tofemusic.core.config.ModuleConfigurationException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModuleSelectionTest {

    @Test
    void exactlyOneModeIsSelected() throws Exception {
        assertEquals(MusicMode.INDIVIDUAL, ModuleSelection.select(true, false));
        assertEquals(MusicMode.GROUP, ModuleSelection.select(false, true));
    }

    @Test
    void bothModesAreRejectedWithAClearMessage() {
        ModuleConfigurationException error = assertThrows(ModuleConfigurationException.class,
                () -> ModuleSelection.select(true, true));
        assertTrue(error.getMessage().contains("both"), error.getMessage());
        assertTrue(error.getMessage().contains("individual"), error.getMessage());
        assertTrue(error.getMessage().contains("group"), error.getMessage());
    }

    @Test
    void noModeIsRejectedWithAClearMessage() {
        ModuleConfigurationException error = assertThrows(ModuleConfigurationException.class,
                () -> ModuleSelection.select(false, false));
        assertTrue(error.getMessage().contains("no music mode"), error.getMessage());
    }

    @Test
    void theDefaultConfigSelectsIndividual() throws Exception {
        assertEquals(MusicMode.INDIVIDUAL, ModuleSelection.select(CoreConfig.defaults()));
    }

    @Test
    void modeIdsAreNamespacedCoreModules() {
        assertEquals("tofemusic:individual", MusicMode.INDIVIDUAL.moduleId().key());
        assertEquals("tofemusic:group", MusicMode.GROUP.moduleId().key());
    }
}
