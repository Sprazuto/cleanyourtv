package com.gathin.tvhome;

/**
 * Providers write emoji into the text they publish — weather glyphs, prayer icons, coloured squares,
 * flag pairs, keycaps — and whatever the launcher's fonts pick for them reads as clip-art on the Home
 * screen. {@link #strip(CharSequence)} takes those picture glyphs out of a provider string at the render
 * layer and tidies the spacing and edge separators they leave behind ("☁ 23°" → "23°"), keeping the
 * words themselves untouched. Vector icons the provider serves as images are unaffected and stay.
 */
final class Emoji {
    private Emoji() {
    }

    static String strip(CharSequence s) {
        if (s == null) return null;
        int n = s.length();
        StringBuilder out = new StringBuilder(n);
        for (int i = 0; i < n; i++) {
            int cp = Character.codePointAt(s, i);
            if (!isEmoji(cp)) out.appendCodePoint(cp);
            i += Character.charCount(cp) - 1;
        }
        return tidy(out.toString());
    }

    private static boolean isEmoji(int cp) {
        if (cp >= 0x1F000 && cp <= 0x1FAFF) return true;             // pictographs, flags, keycaps, supplemental
        if (cp == 0x200D || cp == 0x20E3) return true;               // joiner and keycap mark
        if (cp >= 0xFE00 && cp <= 0xFE0F) return true;               // variation selectors
        if (cp >= 0xE0020) return true;                              // tag characters
        if (cp >= 0x2600 && cp <= 0x27BF) return true;               // misc symbols + dingbats (★☁✓ etc.)
        if (cp >= 0x2300 && cp <= 0x23FF) return true;               // misc technical (⌚⏰⏳⏩ etc.)
        if (cp >= 0x25A0 && cp <= 0x25FF) return true;               // geometric shapes (●◆▶■)
        if (cp >= 0x2B00 && cp <= 0x2BFF) return true;               // misc symbols and arrows (⭐⬛🟧)
        return cp == 0x203C || cp == 0x2049 || cp == 0x3030 || cp == 0x303D
                || cp == 0x3297 || cp == 0x3299;
    }

    /** Collapses the gaps a stripped glyph leaves: doubled spaces and dangling separators at the edges. */
    private static String tidy(String s) {
        String out = s.replaceAll("\\s{2,}", " ").replaceAll("([·]\\s*){2,}", "· ").trim();
        int a = 0, b = out.length();
        while (a < b && isSeparator(out.charAt(a))) a++;
        while (b > a && isSeparator(out.charAt(b - 1))) b--;
        return out.substring(a, b).replaceAll("\\s{2,}", " ").trim();
    }

    private static boolean isSeparator(char c) {
        return c == ' ' || c == '·' || c == '•' || c == '|' || c == '-' || c == '–' || c == '—'
                || c == ':' || c == '/' || c == '~';
    }
}
