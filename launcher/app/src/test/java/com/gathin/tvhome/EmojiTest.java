package com.gathin.tvhome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class EmojiTest {
    @Test public void pictureGlyphsComeOutOfProviderText() {
        assertEquals("23°", Emoji.strip("☁ 23°"));
        assertEquals("Subuh dalam 4h 55m", Emoji.strip("🕌 Subuh dalam 4h 55m"));
        assertEquals("11 Rajab 1448", Emoji.strip("🌙 11 Rajab 1448"));
        assertEquals("Subuh 04.06", Emoji.strip("🌅 Subuh 04.06"));
    }

    @Test public void surrogatePairsAndJoinersGoToo() {
        assertEquals("Berita", Emoji.strip("📺 Berita"));
        assertEquals("Jakarta", Emoji.strip("🇮🇩 Jakarta"));
        assertEquals("A B", Emoji.strip("A ⚽ B"));
        assertEquals("3", Emoji.strip("3️⃣"));
    }

    @Test public void plainTextIsUntouched() {
        assertEquals("The Man With The Bag", Emoji.strip("The Man With The Bag"));
        assertEquals("A - B · C", Emoji.strip("A - B · C"));
        assertEquals("Tom & Jerry", Emoji.strip("Tom & Jerry"));
    }

    @Test public void danglingSeparatorsAreTrimmed() {
        assertEquals("Berita", Emoji.strip("⛈️ · Berita"));
        assertEquals("Cuaca", Emoji.strip("Cuaca 🌡️"));
        assertEquals("", Emoji.strip("🌙"));
    }

    @Test public void nullStaysNull() {
        assertNull(Emoji.strip(null));
    }
}
