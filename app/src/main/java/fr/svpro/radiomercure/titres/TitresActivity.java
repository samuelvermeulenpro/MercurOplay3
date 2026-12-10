package fr.svpro.radiomercure.titres;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.CompositeDateValidator;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.DateValidatorPointForward;
import com.google.android.material.datepicker.MaterialDatePicker;

import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import fr.svpro.radiomercure.R;
import fr.svpro.radiomercure.util.Config;
import okhttp3.Call;

/**
 * "Titres diffusés": what was played on air, one day at a time over the last
 * {@link Config#TITRES_HISTORY_DAYS} days, with an artist/title filter - the app side of
 * radiomercure.fr/titres-diffuses/.
 */
public class TitresActivity extends AppCompatActivity {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final String STATE_DAY = "state_day";
    /** Today's list is refreshed this often while on screen (the API caches for 30 s). */
    private static final long TODAY_REFRESH_MS = 60_000L;

    private static final DateTimeFormatter API_DAY = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter LABEL_DAY =
            DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH);
    private static final DateTimeFormatter LABEL_DAY_YEAR =
            DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH);

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refreshToday = this::refreshIfToday;

    private LocalDate day;
    private List<Titre> titres = Collections.emptyList();
    private Call pending;

    private SwipeRefreshLayout swipeRefresh;
    private ProgressBar progressLoading;
    private LinearLayout layoutEmpty;
    private TextView textEmptyMessage;
    private TextView textDay;
    private TextView textCount;
    private ImageButton buttonPrevDay;
    private ImageButton buttonNextDay;
    private EditText editSearch;
    private ImageButton buttonClearSearch;
    private RecyclerView recycler;
    private TitresAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_titres);

        swipeRefresh = findViewById(R.id.swipeRefresh);
        progressLoading = findViewById(R.id.progressLoading);
        layoutEmpty = findViewById(R.id.layoutEmpty);
        textEmptyMessage = findViewById(R.id.textEmptyMessage);
        textDay = findViewById(R.id.textDay);
        textCount = findViewById(R.id.textCount);
        buttonPrevDay = findViewById(R.id.buttonPrevDay);
        buttonNextDay = findViewById(R.id.buttonNextDay);
        editSearch = findViewById(R.id.editSearch);
        buttonClearSearch = findViewById(R.id.buttonClearSearch);
        recycler = findViewById(R.id.recyclerTitres);

        adapter = new TitresAdapter();
        recycler.setLayoutManager(new LinearLayoutManager(this));
        recycler.setAdapter(adapter);

        findViewById(R.id.buttonBack).setOnClickListener(v -> finish());
        findViewById(R.id.buttonOpenSite).setOnClickListener(v -> openOnSite());
        buttonPrevDay.setOnClickListener(v -> showDay(day.minusDays(1)));
        buttonNextDay.setOnClickListener(v -> showDay(day.plusDays(1)));
        textDay.setOnClickListener(v -> pickDay());
        buttonClearSearch.setOnClickListener(v -> editSearch.setText(""));
        editSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                buttonClearSearch.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);
                render(true);
            }
        });

        swipeRefresh.setColorSchemeResources(R.color.brand_orange, R.color.brand_blue);
        swipeRefresh.setOnRefreshListener(() -> load(false));

        String saved = savedInstanceState != null ? savedInstanceState.getString(STATE_DAY) : null;
        day = saved != null ? LocalDate.parse(saved, API_DAY) : today();
        showDay(day);
    }

    @Override
    protected void onSaveInstanceState(@androidx.annotation.NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_DAY, day.format(API_DAY));
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.postDelayed(refreshToday, TODAY_REFRESH_MS);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(refreshToday);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (pending != null) pending.cancel();
        super.onDestroy();
    }

    private static LocalDate today() {
        return LocalDate.now(PARIS);
    }

    private LocalDate firstDay() {
        return today().minusDays(Config.TITRES_HISTORY_DAYS);
    }

    private void showDay(LocalDate newDay) {
        LocalDate today = today();
        if (newDay.isAfter(today)) newDay = today;
        if (newDay.isBefore(firstDay())) newDay = firstDay();
        day = newDay;

        String label = day.format(day.getYear() == today.getYear() ? LABEL_DAY : LABEL_DAY_YEAR);
        if (day.equals(today)) {
            label = getString(R.string.titres_today_format, label);
        } else if (day.equals(today.minusDays(1))) {
            label = getString(R.string.titres_yesterday_format, label);
        }
        textDay.setText(label);
        setEnabled(buttonPrevDay, day.isAfter(firstDay()));
        setEnabled(buttonNextDay, day.isBefore(today));

        titres = Collections.emptyList();
        load(true); // first, so render() sees the request pending and shows no "0 titres"
        render(true);
    }

    private static void setEnabled(View button, boolean enabled) {
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : 0.3f);
    }

    /** @param showSpinner true for a new day (empty list), false for a refresh in place */
    private void load(boolean showSpinner) {
        if (pending != null) pending.cancel();
        if (showSpinner && !swipeRefresh.isRefreshing()) progressLoading.setVisibility(View.VISIBLE);
        LocalDate requested = day;
        pending = TitresRepository.getInstance().fetchDay(requested.format(API_DAY),
                new TitresRepository.Listener() {
                    @Override
                    public void onSuccess(List<Titre> result) {
                        if (isFinishing() || isDestroyed() || !requested.equals(day)) return;
                        pending = null;
                        progressLoading.setVisibility(View.GONE);
                        swipeRefresh.setRefreshing(false);
                        titres = result;
                        render(false);
                    }

                    @Override
                    public void onError(String message) {
                        if (isFinishing() || isDestroyed() || !requested.equals(day)) return;
                        pending = null;
                        progressLoading.setVisibility(View.GONE);
                        swipeRefresh.setRefreshing(false);
                        // Keep a list already on screen (failed refresh); only an empty one says why.
                        if (titres.isEmpty()) {
                            textCount.setVisibility(View.GONE);
                            textEmptyMessage.setText(getString(R.string.titres_error) + "\n" + message);
                            layoutEmpty.setVisibility(View.VISIBLE);
                        }
                    }
                });
    }

    private void refreshIfToday() {
        if (day.equals(today()) && pending == null) load(false);
        handler.postDelayed(refreshToday, TODAY_REFRESH_MS);
    }

    /** @param scrollToTop true when the filter changed, so the first match is in view */
    private void render(boolean scrollToTop) {
        String query = normalize(editSearch.getText().toString());
        List<Titre> shown;
        if (query.isEmpty()) {
            shown = titres;
        } else {
            shown = new ArrayList<>();
            List<String> words = Arrays.asList(query.split("\\s+"));
            for (Titre t : titres) {
                String haystack = normalize(t.artiste + " " + t.titre + " " + t.album);
                boolean all = true;
                for (String w : words) {
                    if (!haystack.contains(w)) {
                        all = false;
                        break;
                    }
                }
                if (all) shown.add(t);
            }
        }
        // Like the website: the newest entry of today is what's on air right now.
        Titre now = day.equals(today()) && !titres.isEmpty() ? titres.get(0) : null;
        adapter.submit(shown, now);
        if (scrollToTop) recycler.scrollToPosition(0);

        boolean loading = pending != null && titres.isEmpty();
        if (loading) {
            textCount.setVisibility(View.GONE);
            layoutEmpty.setVisibility(View.GONE);
            return;
        }
        textCount.setVisibility(View.VISIBLE);
        textCount.setText(query.isEmpty()
                ? getResources().getQuantityString(R.plurals.titres_count, titres.size(), titres.size())
                : getResources().getQuantityString(R.plurals.titres_match_count, shown.size(), shown.size()));
        if (shown.isEmpty()) {
            textEmptyMessage.setText(query.isEmpty() ? R.string.titres_empty : R.string.titres_no_match);
            layoutEmpty.setVisibility(View.VISIBLE);
        } else {
            layoutEmpty.setVisibility(View.GONE);
        }
    }

    /** Lower case without accents, so "veronique" finds "Véronique". */
    private static String normalize(String s) {
        String decomposed = Normalizer.normalize(s.trim(), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
    }

    private void pickDay() {
        // MaterialDatePicker works in UTC-midnight millis.
        long first = firstDay().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        long last = today().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        CalendarConstraints constraints = new CalendarConstraints.Builder()
                .setStart(first)
                .setEnd(last)
                .setOpenAt(day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
                .setValidator(CompositeDateValidator.allOf(Arrays.asList(
                        DateValidatorPointForward.from(first),
                        DateValidatorPointBackward.before(last + 1))))
                .build();
        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(R.string.titres_pick_day)
                .setSelection(day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
                .setCalendarConstraints(constraints)
                .build();
        picker.addOnPositiveButtonClickListener(selection -> {
            if (selection == null) return;
            showDay(Instant.ofEpochMilli(selection).atZone(ZoneOffset.UTC).toLocalDate());
        });
        picker.show(getSupportFragmentManager(), "titres_day");
    }

    private void openOnSite() {
        Uri uri = Uri.parse(Config.TITRES_PAGE_URL).buildUpon()
                .appendQueryParameter("jour", day.format(API_DAY))
                .build();
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (ActivityNotFoundException ignored) {
        }
    }
}
