package io.github.sprazuto.homeglance;

import java.util.ArrayList;
import java.util.List;

/**
 * The smallest RSS reader that suffices: the channel's title and the first item titles, scraped with plain
 * string operations so the JVM tests need no XML stack. Feeds are cached; a parse that finds no item leaves
 * the last copy alone.
 */
final class News {
    static final int COLOUR = 0xFF8D9EAB;

    /** The three feeds fetched by default: one Indonesian wire, one Indonesian general, one English tech. */
    static final String[] FEEDS = {
            "https://www.antaranews.com/rss/terkini.xml",
            "https://www.cnnindonesia.com/nasional/rss",
            "https://www.theverge.com/rss/index.xml",
    };

    private News() {
    }

    /** The feed's own name ("ANTARA News", "The Verge"), or the fallback when the tag is missing. */
    static String channel(String xml, String fallback) {
        int item = xml.indexOf("<item");
        String head = item < 0 ? xml : xml.substring(0, item);
        String title = tag(head, "title");
        return title.isEmpty() ? fallback : title;
    }

    /** The first {@code max} item titles, entities and CDATA unwrapped. */
    static List<String> titles(String xml, int max) {
        List<String> out = new ArrayList<>();
        int from = 0;
        while (out.size() < max) {
            int open = xml.indexOf("<item", from);
            if (open < 0) break;
            open = xml.indexOf('>', open);
            int close = xml.indexOf("</item>", open);
            if (open < 0 || close < 0) break;
            String title = tag(xml.substring(open + 1, close), "title");
            if (!title.isEmpty()) out.add(title);
            from = close + 7;
        }
        return out;
    }

    /** The text inside the first {@code <tag>...</tag>}: CDATA unwrapped, the basic entities decoded. */
    static String tag(String xml, String tag) {
        int open = xml.indexOf("<" + tag);
        if (open < 0) return "";
        open = xml.indexOf('>', open);
        int close = xml.indexOf("</" + tag + ">", open);
        if (open < 0 || close < 0) return "";
        String text = xml.substring(open + 1, close);
        if (text.startsWith("<![CDATA[") && text.endsWith("]]>")) text = text.substring(9, text.length() - 3);
        return text.trim()
                .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'");
    }
}
