package fr.svpro.radiomercure.titres;

import androidx.annotation.NonNull;

/** One entry of the "titres diffusés" log: a song, jingle or show opener heard on air. */
public final class Titre {

    /** Local (Paris) time as the site shows it, e.g. "16h55". */
    @NonNull public final String heure;
    /** ISO-8601 instant, used as a stable identity. */
    @NonNull public final String date;
    @NonNull public final String artiste;
    @NonNull public final String titre;
    /** Album or year, when the API provides one (the website shows it; empty otherwise). */
    @NonNull public final String album;
    /**
     * Show this entry belongs to. The API only names the show on some entries; this is
     * carried forward from the entry above, like the show headers on the website.
     */
    @NonNull public final String emission;

    Titre(@NonNull String heure, @NonNull String date, @NonNull String artiste,
          @NonNull String titre, @NonNull String album, @NonNull String emission) {
        this.heure = heure;
        this.date = date;
        this.artiste = artiste;
        this.titre = titre;
        this.album = album;
        this.emission = emission;
    }
}
