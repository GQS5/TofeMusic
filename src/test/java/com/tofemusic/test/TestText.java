package com.tofemusic.test;

/** Text helpers for assertions over rendered legacy output. */
public final class TestText {

    private TestText() {
    }

    /** Drops section-sign color codes (including per-character hex) so words can be matched. */
    public static String plain(String text) {
        if (text == null) {
            return "";
        }
        return text.replaceAll("\u00A7[0-9a-fk-orx]", "");
    }
}
