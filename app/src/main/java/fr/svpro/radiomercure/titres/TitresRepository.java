package fr.svpro.radiomercure.titres;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import fr.svpro.radiomercure.util.Config;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Reads one day of the radiomercure.fr "titres diffusés" log from the theme's REST API. */
public final class TitresRepository {

    public interface Listener {
        void onSuccess(List<Titre> titres);

        void onError(String message);
    }

    private static volatile TitresRepository instance;

    private final OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static TitresRepository getInstance() {
        if (instance == null) {
            synchronized (TitresRepository.class) {
                if (instance == null) instance = new TitresRepository();
            }
        }
        return instance;
    }

    private TitresRepository() {
    }

    /**
     * Fetches the tracks of {@code day} (yyyy-MM-dd, Paris time), newest first. The
     * returned call can be cancelled; the listener runs on the main thread and is not
     * called after a cancel.
     */
    public Call fetchDay(@NonNull String day, @NonNull Listener listener) {
        HttpUrl url = HttpUrl.get(Config.TITRES_API_URL).newBuilder()
                .addQueryParameter("date", day)
                .build();
        Call call = client.newCall(new Request.Builder().url(url).build());
        call.enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call c, @NonNull IOException e) {
                if (c.isCanceled()) return;
                String message = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                mainHandler.post(() -> listener.onError(message));
            }

            @Override
            public void onResponse(@NonNull Call c, @NonNull Response response) {
                try (response) {
                    if (!response.isSuccessful()) throw new IOException("HTTP " + response.code());
                    List<Titre> titres = parse(response.body().string());
                    mainHandler.post(() -> {
                        if (!c.isCanceled()) listener.onSuccess(titres);
                    });
                } catch (Exception e) {
                    if (c.isCanceled()) return;
                    String message = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                    mainHandler.post(() -> listener.onError(message));
                }
            }
        });
        return call;
    }

    static List<Titre> parse(String json) throws Exception {
        JSONArray array = new JSONArray(json);
        List<Titre> titres = new ArrayList<>(array.length());
        String emission = "";
        for (int i = 0; i < array.length(); i++) {
            JSONObject o = array.optJSONObject(i);
            if (o == null) continue;
            String named = o.optString("emission", "").trim();
            if (!named.isEmpty()) emission = named;
            String artiste = o.optString("artiste", "").trim();
            String titre = o.optString("titre", "").trim();
            if (artiste.isEmpty() && titre.isEmpty()) continue;
            titres.add(new Titre(
                    formatHeure(o.optString("heure", "")),
                    o.optString("date", ""),
                    artiste,
                    titre,
                    o.optString("album", "").trim(),
                    emission));
        }
        return titres;
    }

    /** "08:52" → "8h52", as on the website. */
    private static String formatHeure(String hhmm) {
        int colon = hhmm.indexOf(':');
        if (colon <= 0) return hhmm;
        String h = hhmm.substring(0, colon);
        if (h.length() == 2 && h.charAt(0) == '0') h = h.substring(1);
        return h + "h" + hhmm.substring(colon + 1);
    }
}
