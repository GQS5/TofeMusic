package com.tofemusic.core.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The retrying replace behind every data-file write (R-24 hardening). */
@Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class AtomicFilesTest {

    @TempDir
    Path dir;

    @Test
    void replacesTheTargetAndConsumesTheTemporaryFile() throws Exception {
        Path target = Files.writeString(dir.resolve("data.yml"), "old");
        Path temp = Files.writeString(dir.resolve("data.yml.tmp"), "new");

        AtomicFiles.replace(temp, target);

        assertEquals("new", Files.readString(target));
        assertFalse(Files.exists(temp));
    }

    @Test
    void aBrieflyHeldTargetIsStillReplaced() throws Exception {
        Path target = Files.writeString(dir.resolve("held.yml"), "old");
        Path temp = Files.writeString(dir.resolve("held.yml.tmp"), "new");
        CountDownLatch opened = new CountDownLatch(1);
        // Another process (a scanner, a sync client) holds the file for a moment.
        CompletableFuture<Void> holder = CompletableFuture.runAsync(() -> {
            try (InputStream in = Files.newInputStream(target)) {
                opened.countDown();
                Thread.sleep(40);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        opened.await(5, TimeUnit.SECONDS);

        AtomicFiles.replace(temp, target);
        holder.get(5, TimeUnit.SECONDS);

        assertEquals("new", Files.readString(target));
    }

    @Test
    void aMissingTemporaryFileFailsAtOnce() {
        Path target = dir.resolve("absent.yml");
        assertThrows(NoSuchFileException.class, () -> AtomicFiles.replace(dir.resolve("absent.yml.tmp"), target));
    }
}
