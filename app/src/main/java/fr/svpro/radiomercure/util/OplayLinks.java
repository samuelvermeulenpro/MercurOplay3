package fr.svpro.radiomercure.util;

import android.net.Uri;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Recognizes MercurOplay (PeerTube) links (calendar, descriptions), to open them in the app. */
public final class OplayLinks {

    /** Video page: …/w/SHORTUUID, legacy …/videos/watch/UUID or …/videos/embed/ID (playlists …/w/p/… excluded). */
    private static final Pattern VIDEO = Pattern.compile(
            "(?i)^https?://[^/]*oplay[^/]*/(?:w|videos/watch|videos/embed)/(?!p/)([A-Za-z0-9-]+)");
    /** Channel page: …/c/NAME, …/video-channels/NAME or …/@NAME. */
    private static final Pattern CHANNEL = Pattern.compile(
            "(?i)^https?://[^/]*oplay[^/]*/(?:c/|video-channels/|@)([^/?#]+)");
    private static final Pattern URL = Pattern.compile("(?i)https?://[^\\s<>\"']+");

    private OplayLinks() {
    }

    public static boolean isOplay(String url) {
        return url.matches("(?i)^https?://[^/]*oplay[^/]*(/.*)?$");
    }

    /** Video id (shortUUID or UUID) of a replay link, or null. */
    public static String videoId(String url) {
        Matcher m = VIDEO.matcher(url);
        return m.find() ? m.group(1) : null;
    }

    /** Channel name of a channel link, or null. */
    public static String channelName(String url) {
        Matcher m = CHANNEL.matcher(url);
        return m.find() ? Uri.decode(m.group(1)) : null;
    }

    /** First replay link in a description (the website turns it into an embedded player). */
    public static String firstReplay(String text) {
        Matcher m = URL.matcher(text);
        while (m.find()) {
            String url = m.group().replaceAll("[.,;:!?)]+$", "");
            if (videoId(url) != null) return url;
        }
        return null;
    }
}
