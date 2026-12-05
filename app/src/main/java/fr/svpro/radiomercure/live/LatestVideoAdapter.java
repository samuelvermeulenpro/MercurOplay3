package fr.svpro.radiomercure.live;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.RequestOptions;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import fr.svpro.radiomercure.R;
import fr.svpro.radiomercure.peertube.PtVideo;

/**
 * Horizontal "latest published episodes" strip on the live tab: thumbnail, title, channel
 * and a relative publication date, plus a "NOUVEAU" badge for anything published within
 * {@link #NEW_BADGE_WINDOW}. Each card also offers download and share, like the channel list.
 */
public class LatestVideoAdapter extends RecyclerView.Adapter<LatestVideoAdapter.ViewHolder> {

    public interface OnVideoActionListener {
        void onVideoClick(PtVideo video);

        void onDownloadClick(PtVideo video);

        void onShareClick(PtVideo video);
    }

    private static final Duration NEW_BADGE_WINDOW = Duration.ofHours(24);
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("d MMM yyyy", Locale.FRENCH);

    private final List<PtVideo> videos = new ArrayList<>();
    private final OnVideoActionListener listener;

    public LatestVideoAdapter(OnVideoActionListener listener) {
        this.listener = listener;
    }

    public void submitList(List<PtVideo> newVideos) {
        videos.clear();
        videos.addAll(newVideos);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_latest_video, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        PtVideo video = videos.get(position);
        Context context = holder.itemView.getContext();

        holder.title.setText(video.name.isEmpty() ? "-" : video.name);

        Instant published = parseInstant(video.publishedAt);
        String date = published != null ? formatRelativeDate(context, published) : "";
        String channel = video.channelDisplayName;
        if (!channel.isEmpty() && !date.isEmpty()) {
            holder.subtitle.setText(context.getString(R.string.live_latest_subtitle_format, channel, date));
        } else {
            holder.subtitle.setText(channel.isEmpty() ? date : channel);
        }

        boolean isNew = published != null
                && Duration.between(published, Instant.now()).compareTo(NEW_BADGE_WINDOW) < 0;
        holder.badgeNew.setVisibility(isNew ? View.VISIBLE : View.GONE);

        holder.duration.setText(formatDuration(video.durationSeconds));
        holder.duration.setVisibility(video.durationSeconds > 0 ? View.VISIBLE : View.GONE);

        if (!video.thumbnailUrl.isEmpty()) {
            Glide.with(context)
                    .load(video.thumbnailUrl)
                    .apply(new RequestOptions()
                            .placeholder(R.drawable.ic_placeholder_cover)
                            .error(R.drawable.ic_placeholder_cover))
                    .into(holder.thumb);
        } else {
            holder.thumb.setImageResource(R.drawable.ic_placeholder_cover);
        }

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onVideoClick(video);
        });
        holder.buttonDownload.setOnClickListener(v -> {
            if (listener != null) listener.onDownloadClick(video);
        });
        holder.buttonShare.setOnClickListener(v -> {
            if (listener != null) listener.onShareClick(video);
        });
    }

    @Override
    public int getItemCount() {
        return videos.size();
    }

    private static Instant parseInstant(String iso) {
        if (iso == null || iso.isEmpty()) return null;
        try {
            return Instant.parse(iso);
        } catch (Exception e) {
            return null;
        }
    }

    /** "Aujourd'hui", "Hier", "Il y a N jours" (under a week), then an absolute date. */
    private static String formatRelativeDate(Context context, Instant published) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate day = published.atZone(zone).toLocalDate();
        long days = ChronoUnit.DAYS.between(day, LocalDate.now(zone));
        if (days <= 0) return context.getString(R.string.live_latest_today);
        if (days == 1) return context.getString(R.string.live_latest_yesterday);
        if (days < 7) return context.getString(R.string.live_latest_days_ago, (int) days);
        return day.format(DATE_FORMAT);
    }

    private static String formatDuration(long totalSeconds) {
        if (totalSeconds <= 0) return "";
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        return hours > 0
                ? String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
                : String.format(Locale.getDefault(), "%d:%02d", minutes, seconds);
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView thumb;
        final TextView title;
        final TextView subtitle;
        final TextView duration;
        final TextView badgeNew;
        final ImageButton buttonDownload;
        final ImageButton buttonShare;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            thumb = itemView.findViewById(R.id.imageThumb);
            title = itemView.findViewById(R.id.textVideoTitle);
            subtitle = itemView.findViewById(R.id.textVideoSubtitle);
            duration = itemView.findViewById(R.id.badgeDuration);
            badgeNew = itemView.findViewById(R.id.badgeNew);
            buttonDownload = itemView.findViewById(R.id.buttonDownload);
            buttonShare = itemView.findViewById(R.id.buttonShare);
        }
    }
}
