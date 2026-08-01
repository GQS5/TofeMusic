package com.tofemusic.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class InstrumentsTest {

    @Test
    void vanillaIdsHaveNamesAndCustomFallsBack() {
        for (int id = 0; id < 16; id++) {
            assertNotEquals("Custom", Instruments.nameOf(id), "vanilla id " + id + " must have a real name");
        }
        assertEquals("Custom", Instruments.nameOf(16));
    }
}
