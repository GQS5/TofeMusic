package com.tofemusic;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** R-24: one failing shutdown step must not skip the steps after it. */
class PluginShutdownStepTest {

    @Test
    void aFailingStepIsLoggedAndTheNextStepStillRuns() {
        Logger logger = Logger.getLogger("shutdown-step-test");
        logger.setUseParentHandlers(false);
        List<LogRecord> records = new ArrayList<>();
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                records.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        List<String> ran = new ArrayList<>();

        TofeMusicPlugin.shutdownStep(logger, "gui", () -> {
            throw new IllegalStateException("inventory already closed");
        });
        TofeMusicPlugin.shutdownStep(logger, "settings", () -> ran.add("settings flushed"));

        assertEquals(List.of("settings flushed"), ran);
        assertEquals(1, records.size());
        assertEquals(Level.SEVERE, records.get(0).getLevel());
    }
}
