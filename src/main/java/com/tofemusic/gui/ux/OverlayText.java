package com.tofemusic.gui.ux;

/**
 * Pure, Bukkit-free builder that applies a {@link GradientAnimator} to plain
 * text one character at a time. The output is a Minecraft legacy hex string
 * ({@code &x&R&R&G&G&B&B} per character) ready for a display adapter to
 * translate and render; the channel itself is a separate concern.
 */
public final class OverlayText {

    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private OverlayText() {
    }

    /**
     * Colors each character of {@code text} with the gradient sampled at a
     * phase that shifts with wall time, dimmed by {@code alpha} (the fade
     * factor). The whole rainbow sweeps across the text as time advances,
     * giving the disco effect. A literal {@code &} in the source is escaped so
     * it cannot inject stray color codes.
     */
    public static String colorize(String text, GradientAnimator gradient, long nowMillis, double alpha) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String safe = text.replace("&", "&&");
        double phase = gradient.positionAt(nowMillis);
        int length = safe.length();
        double step = 1.0 / length;
        StringBuilder out = new StringBuilder(length * 13 + 1);
        for (int i = 0; i < length; i++) {
            double position = (phase + i * step) % 1.0;
            int color = GradientAnimator.scale(gradient.colorAtPosition(position), alpha);
            out.append(hexCode(color));
            out.append(safe.charAt(i));
        }
        return out.toString();
    }

    /** Legacy hex color code for a 0xRRGGBB color. */
    static String hexCode(int rgb) {
        int r = (rgb >>> 16) & 0xFF;
        int g = (rgb >>> 8) & 0xFF;
        int b = rgb & 0xFF;
        return "&x"
                + "&" + HEX[(r >>> 4) & 0xF] + "&" + HEX[r & 0xF]
                + "&" + HEX[(g >>> 4) & 0xF] + "&" + HEX[g & 0xF]
                + "&" + HEX[(b >>> 4) & 0xF] + "&" + HEX[b & 0xF];
    }
}
