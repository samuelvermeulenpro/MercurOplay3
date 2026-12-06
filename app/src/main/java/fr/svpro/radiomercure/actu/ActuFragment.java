package fr.svpro.radiomercure.actu;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import java.util.List;

import fr.svpro.radiomercure.R;

/** "MercurActu" tab: radiomercure.fr news, from its RSS feed. */
public class ActuFragment extends Fragment {

    /** Cards get at least this width: 1 column on phones, 2-3 on tablets. */
    private static final int MIN_CARD_WIDTH_DP = 360;

    private SwipeRefreshLayout swipeRefresh;
    private ProgressBar progressLoading;
    private LinearLayout layoutEmpty;
    private TextView textEmptyMessage;
    private ArticleAdapter adapter;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_peertube_list, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        swipeRefresh = view.findViewById(R.id.swipeRefresh);
        progressLoading = view.findViewById(R.id.progressLoading);
        layoutEmpty = view.findViewById(R.id.layoutEmpty);
        textEmptyMessage = view.findViewById(R.id.textEmptyMessage);
        ((TextView) view.findViewById(R.id.textHeader)).setText(R.string.actu_title);

        RecyclerView recycler = view.findViewById(R.id.recyclerList);
        int pad = Math.round(8 * getResources().getDisplayMetrics().density);
        recycler.setPadding(pad, recycler.getPaddingTop(), pad, recycler.getPaddingBottom());
        int columns = Math.max(1, getResources().getConfiguration().screenWidthDp / MIN_CARD_WIDTH_DP);
        recycler.setLayoutManager(new GridLayoutManager(requireContext(), columns));
        adapter = new ArticleAdapter(this::openArticle);
        recycler.setAdapter(adapter);

        swipeRefresh.setColorSchemeResources(R.color.brand_orange, R.color.brand_blue);
        swipeRefresh.setOnRefreshListener(this::load);

        List<Article> cached = NewsRepository.getInstance().getCached();
        if (!cached.isEmpty()) {
            adapter.submitList(cached);
            progressLoading.setVisibility(View.GONE);
        }
        load();
    }

    private void load() {
        if (!swipeRefresh.isRefreshing() && adapter.getItemCount() == 0) {
            progressLoading.setVisibility(View.VISIBLE);
        }
        layoutEmpty.setVisibility(View.GONE);
        NewsRepository.getInstance().fetch(new NewsRepository.Callback0() {
            @Override
            public void onSuccess(List<Article> articles) {
                if (!isAdded()) return;
                progressLoading.setVisibility(View.GONE);
                swipeRefresh.setRefreshing(false);
                adapter.submitList(articles);
                if (articles.isEmpty()) {
                    textEmptyMessage.setText(R.string.actu_empty);
                    layoutEmpty.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public void onError(String message) {
                if (!isAdded()) return;
                progressLoading.setVisibility(View.GONE);
                swipeRefresh.setRefreshing(false);
                // Keep showing what we already have; only an empty screen gets the error.
                if (adapter.getItemCount() == 0) {
                    textEmptyMessage.setText(getString(R.string.actu_error) + "\n" + message);
                    layoutEmpty.setVisibility(View.VISIBLE);
                }
            }
        });
    }

    private void openArticle(Article article) {
        startActivity(new Intent(requireContext(), ArticleActivity.class)
                .putExtra(ArticleActivity.EXTRA_ARTICLE, article));
    }
}
