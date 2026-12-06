package fr.svpro.radiomercure.actu;

import android.util.Xml;

import androidx.core.text.HtmlCompat;

import org.xmlpull.v1.XmlPullParser;

import java.io.Reader;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Parses the WordPress RSS 2.0 feed of radiomercure.fr into {@link Article}s. */
final class RssParser {

    private static final String NS_CONTENT = "http://purl.org/rss/1.0/modules/content/";
    private static final String NS_DC = "http://purl.org/dc/elements/1.1/";
    private static final String NS_MEDIA = "http://search.yahoo.com/mrss/";

    private RssParser() {
    }

    static List<Article> parse(Reader reader) throws Exception {
        XmlPullParser parser = Xml.newPullParser();
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
        parser.setInput(reader);

        List<Article> articles = new ArrayList<>();
        Article current = null;
        for (int event = parser.getEventType(); event != XmlPullParser.END_DOCUMENT; event = parser.next()) {
            if (event == XmlPullParser.START_TAG) {
                String name = parser.getName();
                String ns = parser.getNamespace();
                if ("item".equals(name) && ns.isEmpty()) {
                    current = new Article();
                } else if (current != null) {
                    readField(parser, current, ns, name);
                }
            } else if (event == XmlPullParser.END_TAG && "item".equals(parser.getName()) && current != null) {
                if (current.guid.isEmpty()) current.guid = current.link;
                if (!current.title.isEmpty() && !current.link.isEmpty()) articles.add(current);
                current = null;
            }
        }
        return articles;
    }

    private static void readField(XmlPullParser parser, Article a, String ns, String name) throws Exception {
        if (ns.isEmpty()) {
            switch (name) {
                case "title": a.title = decode(parser.nextText()); break;
                case "link": a.link = parser.nextText().trim(); break;
                case "guid": a.guid = parser.nextText().trim(); break;
                case "pubDate": a.publishedAt = parseDate(parser.nextText()); break;
                case "description": a.excerpt = decode(parser.nextText()); break;
                case "category":
                    if (a.category.isEmpty()) a.category = decode(parser.nextText());
                    break;
                case "enclosure":
                    String type = parser.getAttributeValue(null, "type");
                    if (a.imageUrl.isEmpty() && type != null && type.startsWith("image/")) {
                        a.imageUrl = nonNull(parser.getAttributeValue(null, "url"));
                    }
                    break;
                default: break;
            }
        } else if (NS_CONTENT.equals(ns) && "encoded".equals(name)) {
            a.contentHtml = parser.nextText().trim();
        } else if (NS_DC.equals(ns) && "creator".equals(name)) {
            a.author = decode(parser.nextText());
        } else if (NS_MEDIA.equals(ns) && "content".equals(name)) {
            String medium = parser.getAttributeValue(null, "medium");
            if (medium == null || "image".equals(medium)) {
                a.imageUrl = nonNull(parser.getAttributeValue(null, "url"));
            }
        }
    }

    /** Titles/excerpts may carry HTML entities (&#8217;, &amp;…) even inside CDATA. */
    private static String decode(String text) {
        return HtmlCompat.fromHtml(text.trim(), HtmlCompat.FROM_HTML_MODE_LEGACY).toString().trim();
    }

    /** RFC 1123 ("Sat, 05 Dec 2026 15:26:19 +0000"), as WordPress emits it. */
    private static long parseDate(String text) {
        try {
            return ZonedDateTime.parse(text.trim(), DateTimeFormatter.RFC_1123_DATE_TIME)
                    .toInstant().toEpochMilli();
        } catch (Exception e) {
            return 0;
        }
    }

    private static String nonNull(String s) {
        return s == null ? "" : s.trim();
    }
}
