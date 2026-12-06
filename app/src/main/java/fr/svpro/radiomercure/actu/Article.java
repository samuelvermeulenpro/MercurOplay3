package fr.svpro.radiomercure.actu;

import java.io.Serializable;

/** One news item of the radiomercure.fr RSS feed. */
public class Article implements Serializable {

    /** WordPress guid ("https://radiomercure.fr/?p=1435"): stable, used to spot new items. */
    public String guid = "";
    public String title = "";
    /** Public article page, used for "Lire sur le site" and sharing. */
    public String link = "";
    public String author = "";
    /** First category, shown as the orange kicker like on the site. */
    public String category = "";
    /** Publication time in epoch millis, 0 when the feed date couldn't be parsed. */
    public long publishedAt = 0;
    /** Plain-text excerpt ({@code <description>}). */
    public String excerpt = "";
    /** Full article body ({@code <content:encoded>}), HTML. */
    public String contentHtml = "";
    /** Featured image ({@code <media:content>} / enclosure), may be empty. */
    public String imageUrl = "";
}
