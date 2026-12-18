package com.tofemusic.core.storage;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Replacing a file with a freshly written temporary file.
 *
 * <p>On Windows a replace can fail for a moment while another process (an
 * antivirus scanner, a backup or sync client) still holds the target or the
 * temporary file open. Such a sharing failure is retried a few times with a
 * short pause before the write is reported as failed. Errors that cannot be
 * transient (a missing temporary file, a target that must not be replaced)
 * fail at once.</p>
 */
public final class AtomicFiles {

    private static final int ATTEMPTS = 5;
    private static final long BACKOFF_MILLIS = 15;

    private AtomicFiles() {
    }

    /** Moves {@code temp} over {@code target}, atomically where supported. */
    public static void replace(Path temp, Path target) throws IOException {
        for (int attempt = 1; ; attempt++) {
            try {
                try {
                    Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException notAtomic) {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                }
                return;
            } catch (NoSuchFileException | FileAlreadyExistsException permanent) {
                throw permanent;
            } catch (FileSystemException possiblyTransient) {
                if (attempt >= ATTEMPTS) {
                    throw possiblyTransient;
                }
                pause(attempt);
            }
        }
    }

    private static void pause(int attempt) throws IOException {
        try {
            Thread.sleep(BACKOFF_MILLIS * attempt);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted while retrying a file replace", e);
        }
    }
}
