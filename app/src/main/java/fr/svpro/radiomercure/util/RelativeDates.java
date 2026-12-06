package fr.svpro.radiomercure.util;

import android.content.Context;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

import fr.svpro.radiomercure.R;

/** Publication dates as shown on cards: "Aujourd'hui", "Hier", "Il y a N jours", then "5 déc. 2026". */
public final class RelativeDates {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("d MMM yyyy", Locale.FRENCH);

    private RelativeDates() {
    }

    public static String format(Context context, Instant published) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate day = published.atZone(zone).toLocalDate();
        long days = ChronoUnit.DAYS.between(day, LocalDate.now(zone));
        if (days <= 0) return context.getString(R.string.live_latest_today);
        if (days == 1) return context.getString(R.string.live_latest_yesterday);
        if (days < 7) return context.getString(R.string.live_latest_days_ago, (int) days);
        return day.format(DATE_FORMAT);
    }
}
