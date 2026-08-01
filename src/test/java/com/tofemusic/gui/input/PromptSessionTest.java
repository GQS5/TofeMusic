package com.tofemusic.gui.input;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PromptSessionTest {

    @Test
    void closeWithoutResolveFiresCancel() {
        AtomicReference<String> submitted = new AtomicReference<>("none");
        AtomicBoolean cancelled = new AtomicBoolean(false);
        PromptSession session = new PromptSession(submitted::set, () -> cancelled.set(true));

        session.close();

        assertTrue(cancelled.get(), "dismissing the anvil must cancel");
        assertEquals("none", submitted.get(), "cancel must not submit");
    }

    @Test
    void resolveThenCloseFiresSubmitWithText() {
        AtomicReference<String> submitted = new AtomicReference<>("none");
        PromptSession session = new PromptSession(submitted::set, () -> {});
        session.resolve("bad apple");
        assertTrue(session.resolved());

        session.close();

        assertEquals("bad apple", submitted.get());
    }

    @Test
    void emptyInputSubmitsEmptyString() {
        AtomicReference<String> submitted = new AtomicReference<>("none");
        PromptSession session = new PromptSession(submitted::set, () -> {});

        session.resolve("");
        session.close();

        assertEquals("", submitted.get());
    }

    @Test
    void nullTextIsTreatedAsEmpty() {
        AtomicReference<String> submitted = new AtomicReference<>("none");
        PromptSession session = new PromptSession(submitted::set, () -> {});

        session.resolve(null);
        session.close();

        assertEquals("", submitted.get());
    }

    @Test
    void exactlyOneCallbackFires() {
        AtomicReference<String> submitted = new AtomicReference<>("none");
        AtomicBoolean cancelled = new AtomicBoolean(false);
        PromptSession session = new PromptSession(submitted::set, () -> cancelled.set(true));

        session.resolve("song");
        session.close();

        assertEquals("song", submitted.get());
        assertFalse(cancelled.get());
    }

    @Test
    void cancelNeverSubmitsEvenIfTextWasTypedButNotConfirmed() {
        AtomicReference<String> submitted = new AtomicReference<>("none");
        AtomicBoolean cancelled = new AtomicBoolean(false);
        PromptSession session = new PromptSession(submitted::set, () -> cancelled.set(true));

        session.close();

        assertTrue(cancelled.get());
        assertEquals("none", submitted.get());
    }
}
