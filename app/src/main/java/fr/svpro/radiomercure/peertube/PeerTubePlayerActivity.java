package fr.svpro.radiomercure.peertube;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import androidx.media3.ui.PlayerView;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.MoreExecutors;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import fr.svpro.radiomercure.MainActivity;
import fr.svpro.radiomercure.R;
import fr.svpro.radiomercure.playback.PlaybackService;
import fr.svpro.radiomercure.util.Markdown;
import fr.svpro.radiomercure.util.OplayLinks;
import fr.svpro.radiomercure.util.PlaybackPositionStore;

/**
 * PeerTube video player activity: resolves the best playback source (HLS master
 * playlist if available, otherwise the highest-resolution progressive file) before
 * playing via the shared PlaybackService. The playable URI isn't known upfront and
 * must be resolved from the video's details.
 */
@UnstableApi
public class PeerTubePlayerActivity extends AppCompatActivity {

    public static final String EXTRA_VIDEO = "extra_pt_video";

    private PlayerView playerView;
    private MediaController mediaController;
    private ListenableFuture<MediaController> controllerFuture;
    private PeerTubeApiClient apiClient;
    private PtVideo video;

    private String resolvedPlaybackUri;
    private boolean resolutionRequested = false;
    private boolean resolvingLink = false;

    private TextView textTitle;
    private TextView textDate;
    private TextView textDescription;
    private View layoutSupport;
    private TextView textSupport;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_peertube_player);

        video = (PtVideo) getIntent().getSerializableExtra(EXTRA_VIDEO);
        apiClient = PeerTubeApiClient.getInstance(this);

        playerView = findViewById(R.id.playerView);
        textTitle = findViewById(R.id.textPlayerTitle);
        textDate = findViewById(R.id.textPlayerDate);
        textDescription = findViewById(R.id.textPlayerDescription);
        layoutSupport = findViewById(R.id.layoutSupport);
        textSupport = findViewById(R.id.textPlayerSupport);
        ImageButton buttonClose = findViewById(R.id.buttonClose);

        buttonClose.setOnClickListener(v -> finish());

        bindVideo();
    }

    private void bindVideo() {
        if (video == null) return;
        textTitle.setText(video.name);
        textDate.setText(formatDate(video.publishedAt));
        showDescription();
        showSupport();
        loadDetails();
    }

    private void showDescription() {
        Markdown.setTo(textDescription, video.description, this::openLink);
    }

    /** Always shown once known, with a placeholder when the video/channel has no support text. */
    private void showSupport() {
        if (video.support == null) {
            layoutSupport.setVisibility(View.GONE);
            return;
        }
        layoutSupport.setVisibility(View.VISIBLE);
        if (video.support.trim().isEmpty()) {
            textSupport.setMovementMethod(null);
            textSupport.setText(R.string.peertube_support_empty);
            textSupport.setTextColor(getColor(R.color.text_secondary));
        } else {
            Markdown.setTo(textSupport, video.support, this::openLink);
            textSupport.setTextColor(getColor(R.color.text_primary));
        }
    }

    /**
     * Links in the description: a MercurOplay replay plays right here (replacing the current
     * video), a MercurOplay channel opens in the "Émissions" tab, anything else - or a replay
     * the API won't give - in the browser. Same routing as the programme grid.
     */
    private void openLink(String url) {
        String videoId = OplayLinks.videoId(url);
        if (videoId != null) {
            if (resolvingLink) return;
            resolvingLink = true;
            Toast.makeText(this, R.string.peertube_resolving_playback, Toast.LENGTH_SHORT).show();
            apiClient.fetchVideo(videoId, new PeerTubeApiClient.VideoCallback() {
                @Override
                public void onSuccess(PtVideo linked) {
                    resolvingLink = false;
                    if (isFinishing() || isDestroyed()) return;
                    switchToVideo(linked);
                }

                @Override
                public void onError(String message) {
                    resolvingLink = false;
                    if (isFinishing() || isDestroyed()) return;
                    openInBrowser(url);
                }
            });
            return;
        }
        String channel = OplayLinks.channelName(url);
        if (channel != null) {
            startActivity(new Intent(this, MainActivity.class)
                    .putExtra(MainActivity.EXTRA_OPEN_CHANNEL, channel)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            return;
        }
        openInBrowser(url);
    }

    /** Replaces the video shown and played by this player (a replay link in the description). */
    private void switchToVideo(PtVideo linked) {
        if (video != null && linked.id.equals(video.id)) return;
        video = linked;
        getIntent().putExtra(EXTRA_VIDEO, video); // kept if the activity gets recreated
        resolvedPlaybackUri = null;
        resolutionRequested = false;
        bindVideo();
        findViewById(R.id.scrollDetails).scrollTo(0, 0);
        if (mediaController != null) resolveAndPlay();
    }

    private void openInBrowser(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.about_link_error, Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Videos opened from a list only carry PeerTube's truncated description (cut with "...",
     * sometimes mid-link) and no support text: fetch the video's details for both.
     */
    private void loadDetails() {
        if (video.id.isEmpty() || "-1".equals(video.id)) return;
        PtVideo requested = video;
        apiClient.fetchVideo(video.id, new PeerTubeApiClient.VideoCallback() {
            @Override
            public void onSuccess(PtVideo full) {
                // Ignore a late answer for a video the player has since switched away from.
                if (isFinishing() || isDestroyed() || video != requested) return;
                if (!full.description.isEmpty() && !full.description.equals(video.description)) {
                    video.description = full.description;
                    showDescription();
                }
                video.support = full.support != null ? full.support : "";
                showSupport();
            }

            @Override
            public void onError(String message) {
                // Keep the truncated description already shown. Support stays unknown, so
                // its section stays hidden rather than wrongly claiming there is none.
            }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        SessionToken sessionToken = new SessionToken(this, new ComponentName(this, PlaybackService.class));
        controllerFuture = new MediaController.Builder(this, sessionToken).buildAsync();
        controllerFuture.addListener(() -> {
            try {
                mediaController = controllerFuture.get();
                setVideoTrackDisabled(false); // rendering video again now that we're visible
                playerView.setPlayer(mediaController);
                resolveAndPlay();
            } catch (Exception ignored) {
                // Playback controls simply won't be available; nothing else to recover here.
            }
        }, MoreExecutors.directExecutor());
    }

    /**
     * A PeerTube video's playable source (HLS playlist or progressive file) is
     * only known after fetching its full details - resolved once per activity instance.
     */
    private void resolveAndPlay() {
        if (video == null || video.id.isEmpty() || resolutionRequested) return;
        resolutionRequested = true;

        if (resolvedPlaybackUri != null) {
            playResolved();
            return;
        }

        Toast.makeText(this, R.string.peertube_resolving_playback, Toast.LENGTH_SHORT).show();
        apiClient.fetchPlaybackSource(video.id, new PeerTubeApiClient.PlaybackSourceCallback() {
            @Override
            public void onSuccess(String playbackUri) {
                resolvedPlaybackUri = playbackUri;
                playResolved();
            }

            @Override
            public void onError(String message) {
                Toast.makeText(PeerTubePlayerActivity.this,
                        getString(R.string.peertube_playback_error) + " (" + message + ")", Toast.LENGTH_LONG).show();
            }
        });
    }

    private void playResolved() {
        if (mediaController == null || resolvedPlaybackUri == null) return;

        MediaItem currentItem = mediaController.getCurrentMediaItem();
        boolean alreadyPlayingThis = currentItem != null
                && currentItem.localConfiguration != null
                && resolvedPlaybackUri.equals(currentItem.localConfiguration.uri.toString());

        if (!alreadyPlayingThis) {
            MediaMetadata metadata = new MediaMetadata.Builder()
                    .setTitle(video.name)
                    .setArtist(getString(R.string.app_name))
                    .setArtworkUri(!video.thumbnailUrl.isEmpty() ? Uri.parse(video.thumbnailUrl) : null)
                    .build();
            MediaItem mediaItem = new MediaItem.Builder()
                    .setUri(resolvedPlaybackUri)
                    .setMediaId(video.id) // stable id, unlike the resolved URL - used as the resume-position key
                    .setMediaMetadata(metadata)
                    .build();
            mediaController.setMediaItem(mediaItem);
            mediaController.prepare();

            long savedPosition = PlaybackPositionStore.getSavedPosition(this, video.id);
            if (savedPosition > 0) {
                mediaController.seekTo(savedPosition);
            }

            mediaController.play();
        }
    }

    private String formatDate(String isoDate) {
        if (isoDate == null || isoDate.isEmpty()) return "";
        try {
            SimpleDateFormat isoFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
            Date date = isoFormat.parse(isoDate);
            return date != null ? DateFormat.getLongDateFormat(this).format(date) : isoDate;
        } catch (ParseException e) {
            return isoDate;
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Don't pause just because the screen turned off or the app got
        // backgrounded - continue audio-only, disabling video
        // track selection instead (no point decoding frames nobody can see). Re-enabled in
        // onStart() once this player is visible again.
        setVideoTrackDisabled(true);
        playerView.setPlayer(null);
        if (controllerFuture != null) {
            MediaController.releaseFuture(controllerFuture);
        }
        mediaController = null;
        resolutionRequested = false;
    }

    /**
     * Enables/disables video track selection on the shared player. This is a property of
     * the player itself (not this particular controller), so it persists on the underlying
     * ExoPlayer in {@link PlaybackService} across reconnects - disabling it just before this
     * controller is released still leaves playback running audio-only in the background.
     */
    private void setVideoTrackDisabled(boolean disabled) {
        if (mediaController == null) return;
        TrackSelectionParameters params = mediaController.getTrackSelectionParameters()
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, disabled)
                .build();
        mediaController.setTrackSelectionParameters(params);
    }
}