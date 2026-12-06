package fr.svpro.radiomercure;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.media3.common.util.UnstableApi;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.NavigationUI;

import com.google.android.material.bottomnavigation.BottomNavigationView;

import fr.svpro.radiomercure.peertube.PeerTubeApiClient;
import fr.svpro.radiomercure.peertube.PeerTubePlayerActivity;
import fr.svpro.radiomercure.peertube.PtVideo;
import fr.svpro.radiomercure.playback.PlaybackService;
import fr.svpro.radiomercure.util.AppUpdateHelper;
import fr.svpro.radiomercure.actu.ArticleActivity;
import fr.svpro.radiomercure.util.OplayLinks;

public class MainActivity extends AppCompatActivity {

    private static final long EXIT_CONFIRM_WINDOW_MS = 2000L;

    /** Channel name to open in the "Émissions" tab (a channel link tapped in the player). */
    public static final String EXTRA_OPEN_CHANNEL = "extra_open_channel";

    /** MercurOplay replay link to play (a "new episode" notification tapped). */
    public static final String EXTRA_OPEN_VIDEO_URL = "extra_open_video_url";

    /** MercurActu {@link fr.svpro.radiomercure.actu.Article} to open (a news notification tapped). */
    public static final String EXTRA_OPEN_ARTICLE = "extra_open_article";

    private NavController navController;

    private AppUpdateHelper appUpdateHelper;
    private long lastBackPressTime = 0L;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Fragment navHostFragment = getSupportFragmentManager()
                .findFragmentById(R.id.navHostFragment);
        navController = navHostFragment instanceof NavHostFragment
                ? ((NavHostFragment) navHostFragment).getNavController()
                : null;

        if (navController != null) {
            BottomNavigationView bottomNav = findViewById(R.id.bottomNav);
            NavigationUI.setupWithNavController(bottomNav, navController);

            // "Contact" isn't a NavController destination (it's a plain form Activity), so
            // it can't be wired through NavigationUI like the other tabs. Intercepting the
            // click here - after setupWithNavController - only replaces the tap listener;
            // the destination-changed listener that keeps the correct tab highlighted (set
            // up by setupWithNavController above) stays attached to navController and keeps
            // working normally.
            bottomNav.setOnItemSelectedListener(item -> {
                if (item.getItemId() == R.id.action_open_contact) {
                    startActivity(new Intent(this, fr.svpro.radiomercure.contact.ContactActivity.class));
                    return false; // don't visually select this item; leave the real tab highlighted
                }
                return NavigationUI.onNavDestinationSelected(item, navController);
            });
        }

        // Back press: let normal in-graph navigation happen first (e.g. PeerTube videos ->
        // channels list). Only once there's nothing left to pop - i.e. we're at a top-level
        // tab - does a double-tap-to-exit take over, explicitly stopping the shared playback
        // service rather than just backgrounding the app (which keeps it running on purpose).
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                // Only pop when there's somewhere to go back to: popBackStack() on the last
                // entry (the start destination) would also pop it, leaving the NavController
                // empty - the next bottom-nav tap then crashed in onNavDestinationSelected.
                if (navController != null && navController.getPreviousBackStackEntry() != null
                        && navController.popBackStack()) {
                    return;
                }
                long now = System.currentTimeMillis();
                if (now - lastBackPressTime < EXIT_CONFIRM_WINDOW_MS) {
                    exitAppAndStopPlayback();
                } else {
                    lastBackPressTime = now;
                    Toast.makeText(MainActivity.this, R.string.exit_confirm_message, Toast.LENGTH_SHORT).show();
                }
            }
        });

        ImageButton buttonAbout = findViewById(R.id.buttonAbout);
        buttonAbout.setOnClickListener(v -> startActivity(new Intent(this, AboutActivity.class)));

        // Must be registered unconditionally here (not inside a click listener or callback)
        // so the launcher exists before the Activity reaches STARTED.
        ActivityResultLauncher<IntentSenderRequest> updateLauncher = registerForActivityResult(
                new ActivityResultContracts.StartIntentSenderForResult(),
                result -> { /* Play Core reports progress via the install-state listener instead. */ });
        appUpdateHelper = new AppUpdateHelper(this, updateLauncher, findViewById(R.id.mainRoot));

        // Android 13+: notifications need a runtime permission. Asked from here (not at
        // first playback) so the episode and news announcements work without ever pressing play.
        ActivityResultLauncher<String> notificationPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(), granted -> { });
        if (savedInstanceState == null) {
            openChannelFromIntent(getIntent());
            openVideoFromIntent(getIntent());
            openArticleFromIntent(getIntent());
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            }
        }
    }

    @Override
    protected void onNewIntent(@NonNull Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        openChannelFromIntent(intent);
        openVideoFromIntent(intent);
        openArticleFromIntent(intent);
    }

    /** Opens a news article over the "Actu" tab, so Back lands on the news list. */
    private void openArticleFromIntent(Intent intent) {
        java.io.Serializable article = intent.getSerializableExtra(EXTRA_OPEN_ARTICLE);
        if (article == null) return;
        intent.removeExtra(EXTRA_OPEN_ARTICLE); // handled once, not again on recreation
        if (navController != null) {
            BottomNavigationView bottomNav = findViewById(R.id.bottomNav);
            bottomNav.setSelectedItemId(R.id.actuFragment);
        }
        startActivity(new Intent(this, ArticleActivity.class)
                .putExtra(ArticleActivity.EXTRA_ARTICLE, article));
    }

    /** Plays a replay in the PeerTube player; the browser if the API won't give it. */
    private void openVideoFromIntent(Intent intent) {
        String url = intent.getStringExtra(EXTRA_OPEN_VIDEO_URL);
        if (url == null) return;
        intent.removeExtra(EXTRA_OPEN_VIDEO_URL); // handled once, not again on recreation
        String videoId = OplayLinks.videoId(url);
        if (videoId == null) return;
        Toast.makeText(this, R.string.peertube_resolving_playback, Toast.LENGTH_SHORT).show();
        PeerTubeApiClient.getInstance(this).fetchVideo(videoId, new PeerTubeApiClient.VideoCallback() {
            @Override
            public void onSuccess(PtVideo video) {
                if (isFinishing() || isDestroyed()) return;
                startActivity(new Intent(MainActivity.this, PeerTubePlayerActivity.class)
                        .putExtra(PeerTubePlayerActivity.EXTRA_VIDEO, video));
            }

            @Override
            public void onError(String message) {
                if (isFinishing() || isDestroyed()) return;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (android.content.ActivityNotFoundException ignored) {
                }
            }
        });
    }

    /**
     * Opens a channel's videos under the "Émissions" tab: selecting the tab first keeps it
     * highlighted and makes Back return to the channel list, as when browsing there.
     */
    private void openChannelFromIntent(Intent intent) {
        String channel = intent.getStringExtra(EXTRA_OPEN_CHANNEL);
        if (channel == null || navController == null) return;
        intent.removeExtra(EXTRA_OPEN_CHANNEL); // handled once, not again on recreation
        BottomNavigationView bottomNav = findViewById(R.id.bottomNav);
        bottomNav.setSelectedItemId(R.id.peertubeChannelsFragment);
        Bundle args = new Bundle();
        args.putString("channelName", channel);
        args.putString("channelDisplayName", channel);
        navController.navigate(R.id.peertubeVideosFragment, args);
    }

    /**
     * A deliberate hard exit: unlike pressing Home (which should keep the live stream/
     * PeerTube video playing in the background, by design), this explicitly stops
     * the shared {@link PlaybackService} - releasing the player/session and dismissing the
     * notification - before closing every Activity in the app's task.
     */
    @OptIn(markerClass = UnstableApi.class)
    private void exitAppAndStopPlayback() {
        stopService(new Intent(this, PlaybackService.class));
        finishAffinity();
    }

    @Override
    protected void onResume() {
        super.onResume();
        appUpdateHelper.checkForUpdate();
    }

    @Override
    protected void onDestroy() {
        appUpdateHelper.unregister();
        super.onDestroy();
    }
}
