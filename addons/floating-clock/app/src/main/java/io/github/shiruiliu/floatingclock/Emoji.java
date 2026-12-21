package io.github.shiruiliu.floatingclock;

/**
 * Strips emoji and symbol decoration out of text other apps hand us (notification titles, calendar
 * summaries) before the pill draws it — the pill's look is digits and canvas icons, never emoji.
 * Also collapses the whitespace a stripped run leaves behind.
 */
final class Emoji {

    private static final java.util.regex.Pattern EMOJI = java.util.regex.Pattern.compile(
            "[\\u2600-\\u27BF\\x{1F000}-\\x{1FAFF}\\x{FE00}-\\x{FE0F}\\x{200D}\\x{20E3}"
                    + "\\x{E0020}-\\x{E007F}]");
    private static final java.util.regex.Pattern SPACE = java.util.regex.Pattern.compile("\\s+");

    private Emoji() {
    }

    static String strip(CharSequence text) {
        if (text == null) return "";
        return SPACE.matcher(EMOJI.matcher(text).replaceAll(" ")).replaceAll(" ").trim();
    }

    /** A pill-safe short line: stripped, single-spaced, capped at max characters with an ellipsis. */
    static String clip(CharSequence text, int max) {
        String s = strip(text);
        if (s.length() <= max) return s;
        int cut = s.lastIndexOf(' ', max);
        if (cut < max / 2) cut = max;
        return s.substring(0, cut).trim() + "…";
    }
}
