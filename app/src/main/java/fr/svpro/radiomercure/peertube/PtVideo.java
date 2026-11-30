package fr.svpro.radiomercure.peertube;

import java.io.Serializable;

/** A single video, as returned by the video-channel videos listing endpoint. */
public class PtVideo implements Serializable {

    public String id = "";            // numeric video id, used to fetch download files on demand
    public String name = "";
    public String shortUUID = "";
    public String thumbnailUrl = "";  // resolved absolute URL, may be empty
    public String pageUrl = "";       // {instance}/w/{shortUUID} - used for sharing, no extra API call needed
    public String description = "";   // truncatedDescription from the list endpoint
    public String publishedAt = "";   // ISO date string, as returned by the API
    public String channelDisplayName = ""; // owning channel, when the endpoint includes it
    // "Soutenir" text (Markdown). null = not known yet: list endpoints don't carry it, only
    // the single-video details do ("" there when the video/channel has none).
    public String support = null;
    public long durationSeconds = -1;
    public boolean downloadEnabled = true;
}
