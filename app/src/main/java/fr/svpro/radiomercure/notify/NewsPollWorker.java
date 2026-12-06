package fr.svpro.radiomercure.notify;

import android.Manifest;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import fr.svpro.radiomercure.MainActivity;
import fr.svpro.radiomercure.MercurOplayApp;
import fr.svpro.radiomercure.R;
import fr.svpro.radiomercure.actu.Article;
import fr.svpro.radiomercure.actu.NewsRepository;
import okhttp3.OkHttpClient;

/**
 * Polls the radiomercure.fr RSS feed every ~15 min and posts one notification per new
 * article on the "Actualités" channel. Conditional GET (ETag): an unchanged feed costs a
 * bodiless 304.
 *
 * <p>An article is new when its guid wasn't in the previous feed. The first run only
 * records what's there, so installing or updating the app doesn't announce old news.
 */
public class NewsPollWorker extends Worker {

    private static final String TAG = "NewsPollWorker";
    private static final String WORK_NAME = "news_poll";
    private static final String PREFS = "news_notifications";
    private static final String KEY_SEEN = "seen_guids";
    private static final String KEY_ETAG = "etag";
    /** Never show more than this many notifications at once (e.g. after days offline). */
    private static final int MAX_NOTIFICATIONS = 3;
    /**
     * Only announce recent posts: deleting an article brings an older, never-seen one into
     * the 10-item feed, which must not be announced as news.
     */
    private static final long MAX_AGE_MS = TimeUnit.DAYS.toMillis(3);

    public NewsPollWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    /** Schedules the periodic poll; UPDATE for the same reason as {@link GotifyPollWorker#schedule}. */
    public static void schedule(Context context) {
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                NewsPollWorker.class, 15, TimeUnit.MINUTES)
                .setConstraints(new Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build())
                .build();
        WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request);
    }

    @NonNull
    @Override
    public Result doWork() {
        SharedPreferences prefs = getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> seen = prefs.getStringSet(KEY_SEEN, null);
        boolean firstRun = seen == null;

        NewsRepository.FeedResult result;
        try {
            // No ETag on the first run: we need the body to seed the seen set.
            result = NewsRepository.getInstance().fetchBlocking(firstRun ? null : prefs.getString(KEY_ETAG, null));
        } catch (Exception e) {
            Log.w(TAG, "News poll failed", e);
            return Result.retry();
        }
        if (result.articles == null) return Result.success(); // 304: nothing new

        List<Article> fresh = new ArrayList<>();
        Set<String> current = new HashSet<>();
        long now = System.currentTimeMillis();
        for (Article a : result.articles) {
            current.add(a.guid);
            if (!firstRun && !seen.contains(a.guid) && now - a.publishedAt < MAX_AGE_MS) fresh.add(a);
        }
        // Remember only what the feed holds now, so the set doesn't grow forever.
        prefs.edit()
                .putStringSet(KEY_SEEN, current)
                .putString(KEY_ETAG, result.etag)
                .apply();
        if (fresh.isEmpty()) return Result.success();

        // The feed lists newest first; post oldest first so the newest ends up on top.
        Collections.reverse(fresh);
        if (fresh.size() > MAX_NOTIFICATIONS) {
            fresh = fresh.subList(fresh.size() - MAX_NOTIFICATIONS, fresh.size());
        }
        OkHttpClient client = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build();
        for (Article a : fresh) notify(client, a);
        return Result.success();
    }

    private void notify(OkHttpClient client, Article a) {
        Context ctx = getApplicationContext();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        int id = a.guid.hashCode();
        Intent intent = new Intent(ctx, MainActivity.class)
                .putExtra(MainActivity.EXTRA_OPEN_ARTICLE, a)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent tap = PendingIntent.getActivity(ctx, id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String text = a.excerpt.isEmpty() ? a.category : a.excerpt;
        NotificationCompat.Builder builder = new NotificationCompat.Builder(ctx, MercurOplayApp.NEWS_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_newspaper)
                .setContentTitle(a.title)
                .setContentText(text)
                .setSubText(ctx.getString(R.string.actu_title))
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(tap)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT);

        Bitmap image = a.imageUrl.isEmpty() ? null : GotifyPollWorker.downloadImage(client, a.imageUrl);
        if (image != null) {
            builder.setLargeIcon(image)
                    .setStyle(new NotificationCompat.BigPictureStyle()
                            .bigPicture(image)
                            .bigLargeIcon((Bitmap) null)
                            .setSummaryText(text));
        }
        try {
            NotificationManagerCompat.from(ctx).notify(TAG, id, builder.build());
        } catch (SecurityException e) {
            Log.w(TAG, "Notification permission revoked", e);
        }
    }
}
