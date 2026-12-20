package io.github.sprazuto.homeglance;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class NewsTest {
    private static final String RSS = "<?xml version=\"1.0\"?><rss><channel>"
            + "<title>ANTARA News - Terkini</title><link>https://www.antaranews.com</link>"
            + "<item><title><![CDATA[Harga cabai rawit di pasar Bandung turun]]></title>"
            + "<link>https://www.antaranews.com/x</link></item>"
            + "<item><title>Second &amp; third headline</title></item>"
            + "<item><title></title></item>"
            + "</channel></rss>";

    @Test public void channelReadsTheFeedName() {
        assertEquals("ANTARA News - Terkini", News.channel(RSS, "News"));
        assertEquals("News", News.channel("<rss/>", "News"));
    }

    @Test public void titlesUnwrapCdataAndEntities() {
        List<String> t = News.titles(RSS, 5);
        assertEquals(2, t.size());
        assertEquals("Harga cabai rawit di pasar Bandung turun", t.get(0));
        assertEquals("Second & third headline", t.get(1));
    }

    @Test public void titlesRespectTheCap() {
        assertEquals(1, News.titles(RSS, 1).size());
        assertTrue(News.titles("<rss/>", 3).isEmpty());
    }
}
