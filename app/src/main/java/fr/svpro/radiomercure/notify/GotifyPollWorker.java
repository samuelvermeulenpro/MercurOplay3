package fr.svpro.radiomercure.notify;

import android.Manifest;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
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

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

import fr.svpro.radiomercure.MainActivity;
import fr.svpro.radiomercure.MercurOplayApp;
import fr.svpro.radiomercure.R;
import fr.svpro.radiomercure.util.Config;
import fr.svpro.radiomercure.util.OplayLinks;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Periodically reads the Gotify messages announcing new episodes (posted by
 * {@code server/gotify/peertube_to_gotify.py}) and shows one notification per new message.
 *
 * <p>Polling through WorkManager rather than holding Gotify's /stream WebSocket open: no
 * permanent foreground-service notification and next to no battery use, at the cost of a
 * delay of up to ~15 min (Android's minimum periodic interval, stretched by Doze).
 *
 * <p>The first run after install only records the newest message id, so a fresh install
 * isn't greeted by a burst of old announcements.
 */
public class GotifyPollWorker extends Worker {

    private static final String TAG = "GotifyPollWorker";
    private static final String WORK_NAME = "gotify_poll";
    private static final String PREFS = "gotify_notifications";
    private static final String KEY_LAST_ID = "last_message_id";
    /** Messages fetched per poll - more than enough for a 15 min window. */
    private static final int FETCH_LIMIT = 20;
    /** Never show more than this many notifications at once (e.g. after days offline). */
    private static final int MAX_NOTIFICATIONS = 5;

    public GotifyPollWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    /**
     * Schedules the periodic poll (idempotent - called on every app start).
     *
     * <p>UPDATE rather than KEEP: replacing the APK (in-app update, adb install -r) can drop
     * the JobScheduler job while WorkManager's database still lists the work as ENQUEUED.
     * KEEP then never re-registers it and notifications silently stop for good. UPDATE
     * re-submits it to the system scheduler on every start, keeping its period timing.
     */
    public static void schedule(Context context) {
        WorkManager wm = WorkManager.getInstance(context);
        if (Config.GOTIFY_CLIENT_TOKEN.isEmpty()) {
            wm.cancelUniqueWork(WORK_NAME);
            return;
        }
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                GotifyPollWorker.class, 15, TimeUnit.MINUTES)
                .setConstraints(new Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build())
                .build();
        wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request);
    }

    @NonNull
    @Override
    public Result doWork() {
        if (Config.GOTIFY_CLIENT_TOKEN.isEmpty()) return Result.success();
        OkHttpClient client = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build();
        List<JSONObject> messages;
        try {
            messages = fetchMessages(client);
        } catch (Exception e) {
            Log.w(TAG, "Gotify poll failed", e);
            return Result.retry();
        }

        SharedPreferences prefs = getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long lastId = prefs.getLong(KEY_LAST_ID, -1);
        long maxId = lastId;
        List<JSONObject> fresh = new ArrayList<>();
        for (JSONObject m : messages) {
            long id = m.optLong("id", -1);
            if (id > maxId) maxId = id;
            if (lastId >= 0 && id > lastId) fresh.add(m);
        }
        if (maxId != lastId || lastId < 0) prefs.edit().putLong(KEY_LAST_ID, Math.max(maxId, 0)).apply();
        if (fresh.isEmpty()) return Result.success();

        // Gotify lists newest first; post oldest first so the newest ends up on top.
        Collections.reverse(fresh);
        if (fresh.size() > MAX_NOTIFICATIONS) {
            fresh = fresh.subList(fresh.size() - MAX_NOTIFICATIONS, fresh.size());
        }
        for (JSONObject m : fresh) notify(client, m);
        return Result.success();
    }

    private List<JSONObject> fetchMessages(OkHttpClient client) throws Exception {
        Request request = new Request.Builder()
                .url(Config.GOTIFY_URL + "/message?limit=" + FETCH_LIMIT)
                .header("X-Gotify-Key", Config.GOTIFY_CLIENT_TOKEN)
                .build();
        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful()) throw new IllegalStateException("HTTP " + response.code());
            JSONArray arr = new JSONObject(response.body().string()).optJSONArray("messages");
            List<JSONObject> out = new ArrayList<>();
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) out.add(arr.getJSONObject(i));
            }
            return out;
        }
    }

    private void notify(OkHttpClient client, JSONObject m) {
        Context ctx = getApplicationContext();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        String title = m.optString("title", "");
        if (title.isEmpty()) title = ctx.getString(R.string.notify_new_episode_default_title);
        String text = m.optString("message", "");

        // Standard Gotify client extras: click.url (opened on tap) and bigImageUrl.
        JSONObject extras = m.optJSONObject("extras");
        JSONObject notif = extras != null ? extras.optJSONObject("client::notification") : null;
        JSONObject click = notif != null ? notif.optJSONObject("click") : null;
        String url = click != null ? click.optString("url", "") : "";
        String imageUrl = notif != null ? notif.optString("bigImageUrl", "") : "";

        NotificationCompat.Builder builder = new NotificationCompat.Builder(ctx, MercurOplayApp.EPISODES_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_headset)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(buildTapIntent(ctx, url, (int) m.optLong("id")))
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT);

        Bitmap image = imageUrl.isEmpty() ? null : downloadImage(client, imageUrl);
        if (image != null) {
            builder.setLargeIcon(image)
                    .setStyle(new NotificationCompat.BigPictureStyle()
                            .bigPicture(image)
                            .bigLargeIcon((Bitmap) null)
                            .setSummaryText(text));
        }
        try {
            NotificationManagerCompat.from(ctx).notify(TAG, (int) m.optLong("id"), builder.build());
        } catch (SecurityException e) {
            Log.w(TAG, "Notification permission revoked", e);
        }
    }

    /** A MercurOplay replay opens in the in-app player, any other link in the browser. */
    private static PendingIntent buildTapIntent(Context ctx, String url, int requestCode) {
        Intent intent;
        if (!url.isEmpty() && OplayLinks.videoId(url) != null) {
            intent = new Intent(ctx, MainActivity.class)
                    .putExtra(MainActivity.EXTRA_OPEN_VIDEO_URL, url)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        } else if (!url.isEmpty()) {
            intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        } else {
            intent = new Intent(ctx, MainActivity.class)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        }
        return PendingIntent.getActivity(ctx, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static Bitmap downloadImage(OkHttpClient client, String url) {
        try (Response response = client.newCall(new Request.Builder().url(url).build()).execute()) {
            if (!response.isSuccessful()) return null;
            return BitmapFactory.decodeStream(response.body().byteStream());
        } catch (Exception e) {
            Log.w(TAG, "Thumbnail download failed: " + url, e);
            return null;
        }
    }
}
