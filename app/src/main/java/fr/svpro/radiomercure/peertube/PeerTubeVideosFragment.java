package fr.svpro.radiomercure.peertube;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import java.util.List;

import fr.svpro.radiomercure.R;

/** Videos of a single PeerTube channel, reached from {@link PeerTubeChannelsFragment}. */
public class PeerTubeVideosFragment extends Fragment {

    private RecyclerView recyclerList;
    private SwipeRefreshLayout swipeRefresh;
    private ProgressBar progressLoading;
    private LinearLayout layoutEmpty;
    private TextView textEmptyMessage;
    private TextView textHeader;

    private PtVideoAdapter adapter;
    private PeerTubeApiClient apiClient;
    private String channelName;

    private VideoActions videoActions;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                              @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_peertube_list, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        recyclerList = view.findViewById(R.id.recyclerList);
        swipeRefresh = view.findViewById(R.id.swipeRefresh);
        progressLoading = view.findViewById(R.id.progressLoading);
        layoutEmpty = view.findViewById(R.id.layoutEmpty);
        textEmptyMessage = view.findViewById(R.id.textEmptyMessage);
        textHeader = view.findViewById(R.id.textHeader);

        Bundle args = getArguments();
        channelName = args != null ? args.getString("channelName", "") : "";
        String channelDisplayName = args != null ? args.getString("channelDisplayName", "") : "";
        textHeader.setText(channelDisplayName.isEmpty() ? getString(R.string.peertube_channels_title) : channelDisplayName);

        ImageButton buttonBack = view.findViewById(R.id.buttonBack);
        buttonBack.setVisibility(View.VISIBLE);
        buttonBack.setOnClickListener(v -> NavHostFragment.findNavController(this).popBackStack());

        videoActions = new VideoActions(this);

        adapter = new PtVideoAdapter(new PtVideoAdapter.OnVideoActionListener() {
            @Override
            public void onVideoClick(PtVideo video) {
                openPlayer(video);
            }

            @Override
            public void onDownloadClick(PtVideo video) {
                videoActions.download(video);
            }

            @Override
            public void onShareClick(PtVideo video) {
                videoActions.share(video);
            }
        });
        recyclerList.setLayoutManager(new LinearLayoutManager(requireContext()));
        recyclerList.setAdapter(adapter);

        swipeRefresh.setColorSchemeResources(R.color.brand_orange, R.color.brand_blue);
        swipeRefresh.setOnRefreshListener(this::loadVideos);

        apiClient = PeerTubeApiClient.getInstance(requireContext());

        loadVideos();
    }

    private void loadVideos() {
        if (channelName.isEmpty()) return;
        if (!swipeRefresh.isRefreshing()) {
            progressLoading.setVisibility(View.VISIBLE);
        }
        layoutEmpty.setVisibility(View.GONE);

        apiClient.fetchChannelVideos(channelName, new PeerTubeApiClient.VideosCallback() {
            @Override
            public void onSuccess(List<PtVideo> videos) {
                if (!isAdded()) return;
                progressLoading.setVisibility(View.GONE);
                swipeRefresh.setRefreshing(false);
                if (videos.isEmpty()) {
                    textEmptyMessage.setText(R.string.peertube_videos_empty);
                    layoutEmpty.setVisibility(View.VISIBLE);
                } else {
                    layoutEmpty.setVisibility(View.GONE);
                    adapter.submitList(videos);
                    // Opened from a bare link (grid, description), the header only has the
                    // channel's technical name: use the real one, carried by its videos.
                    String displayName = videos.get(0).channelDisplayName;
                    if (!displayName.isEmpty() && channelName.contentEquals(textHeader.getText())) {
                        textHeader.setText(displayName);
                    }
                }
            }

            @Override
            public void onError(String message) {
                if (!isAdded()) return;
                progressLoading.setVisibility(View.GONE);
                swipeRefresh.setRefreshing(false);
                textEmptyMessage.setText(getString(R.string.peertube_videos_error) + "\n" + message);
                layoutEmpty.setVisibility(View.VISIBLE);
            }
        });
    }

    // --- Playback --------------------------------------------------------------------

    private void openPlayer(PtVideo video) {
        Intent intent = new Intent(requireContext(), PeerTubePlayerActivity.class);
        intent.putExtra(PeerTubePlayerActivity.EXTRA_VIDEO, video);
        startActivity(intent);
    }
}
