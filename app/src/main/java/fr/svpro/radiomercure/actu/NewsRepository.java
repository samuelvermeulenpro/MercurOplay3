package fr.svpro.radiomercure.actu;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

import fr.svpro.radiomercure.util.Config;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Fetches the radiomercure.fr RSS feed. The last good result is kept in memory so going
 * back to the tab (or opening it after the worker ran) shows articles instantly.
 */
public final class NewsRepository {

    public interface Callback0 {
        void onSuccess(List<Article> articles);

        void onError(String message);
    }

    /** Result of a conditional fetch: {@code articles} is null when the feed is unchanged (304). */
    public static final class FeedResult {
        @Nullable public final List<Article> articles;
        @Nullable public final String etag;

        FeedResult(@Nullable List<Article> articles, @Nullable String etag) {
            this.articles = articles;
            this.etag = etag;
        }
    }

    private static volatile NewsRepository instance;

    private final OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile List<Article> cached = Collections.emptyList();

    public static NewsRepository getInstance() {
        if (instance == null) {
            synchronized (NewsRepository.class) {
                if (instance == null) instance = new NewsRepository();
            }
        }
        return instance;
    }

    private NewsRepository() {
    }

    /** Last successfully loaded articles (empty before the first load). */
    public List<Article> getCached() {
        return cached;
    }

    /** Asynchronous fetch for the UI; the callback runs on the main thread. */
    public void fetch(Callback0 callback) {
        client.newCall(new Request.Builder().url(Config.NEWS_FEED_URL).build()).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                String message = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                mainHandler.post(() -> callback.onError(message));
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) {
                try (response) {
                    if (!response.isSuccessful()) throw new IOException("HTTP " + response.code());
                    List<Article> articles = RssParser.parse(response.body().charStream());
                    cached = articles;
                    mainHandler.post(() -> callback.onSuccess(articles));
                } catch (Exception e) {
                    String message = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                    mainHandler.post(() -> callback.onError(message));
                }
            }
        });
    }

    /**
     * Blocking conditional fetch for the background worker: sends {@code etag} as
     * If-None-Match so an unchanged feed costs a bodiless 304.
     */
    public FeedResult fetchBlocking(@Nullable String etag) throws Exception {
        Request.Builder builder = new Request.Builder().url(Config.NEWS_FEED_URL);
        if (etag != null && !etag.isEmpty()) builder.header("If-None-Match", etag);
        try (Response response = client.newCall(builder.build()).execute()) {
            if (response.code() == 304) return new FeedResult(null, etag);
            if (!response.isSuccessful()) throw new IOException("HTTP " + response.code());
            List<Article> articles = RssParser.parse(response.body().charStream());
            cached = articles;
            return new FeedResult(articles, response.header("ETag"));
        }
    }
}
