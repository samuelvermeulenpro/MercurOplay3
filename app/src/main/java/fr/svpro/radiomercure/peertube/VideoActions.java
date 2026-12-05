package fr.svpro.radiomercure.peertube;

import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import fr.svpro.radiomercure.R;

/**
 * Share and download actions on a {@link PtVideo}, shared by every screen that lists
 * episodes (channel video list, "latest episodes" strip on the live tab).
 *
 * <p>Must be created while the fragment is being set up (onCreate/onViewCreated), since
 * it registers the storage permission request.
 */
public final class VideoActions {

    private final Fragment fragment;
    private final ActivityResultLauncher<String> storagePermissionLauncher;
    private PtVideo pendingDownloadVideo;

    public VideoActions(Fragment fragment) {
        this.fragment = fragment;
        this.storagePermissionLauncher = fragment.registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (granted && pendingDownloadVideo != null) {
                        resolveAndDownload(pendingDownloadVideo);
                    } else if (!granted && fragment.isAdded()) {
                        Toast.makeText(fragment.requireContext(),
                                R.string.download_permission_needed, Toast.LENGTH_LONG).show();
                    }
                    pendingDownloadVideo = null;
                });
    }

    // --- Share ---------------------------------------------------------------------------

    public void share(PtVideo video) {
        if (!fragment.isAdded()) return;
        String title = video.name.isEmpty() ? fragment.getString(R.string.app_name) : video.name;
        String shareText = fragment.getString(R.string.share_text_format, title, video.pageUrl);

        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType("text/plain");
        shareIntent.putExtra(Intent.EXTRA_SUBJECT, title);
        shareIntent.putExtra(Intent.EXTRA_TEXT, shareText);

        fragment.startActivity(Intent.createChooser(shareIntent,
                fragment.getString(R.string.share_chooser_title)));
    }

    // --- Download ------------------------------------------------------------------------

    /**
     * On API 23-28, writing to the public Downloads directory via DownloadManager
     * requires the runtime WRITE_EXTERNAL_STORAGE permission; from API 29 onward
     * DownloadManager can write to public directories without it.
     */
    public void download(PtVideo video) {
        if (!fragment.isAdded()) return;
        boolean needsRuntimePermission = Build.VERSION.SDK_INT <= Build.VERSION_CODES.P;
        boolean granted = !needsRuntimePermission || ContextCompat.checkSelfPermission(
                fragment.requireContext(), android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;

        if (granted) {
            resolveAndDownload(video);
        } else {
            pendingDownloadVideo = video;
            storagePermissionLauncher.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE);
        }
    }

    private void resolveAndDownload(PtVideo video) {
        if (!fragment.isAdded()) return;
        Context context = fragment.requireContext();
        Toast.makeText(context, R.string.peertube_resolving_download, Toast.LENGTH_SHORT).show();
        PeerTubeApiClient.getInstance(context).fetchDownloadUrl(video.id,
                new PeerTubeApiClient.DownloadUrlCallback() {
                    @Override
                    public void onSuccess(String downloadUrl, String suggestedFileName) {
                        if (!fragment.isAdded()) return;
                        startDownload(video, downloadUrl, suggestedFileName);
                    }

                    @Override
                    public void onError(String message) {
                        if (!fragment.isAdded()) return;
                        Toast.makeText(fragment.requireContext(),
                                fragment.getString(R.string.download_failed) + " (" + message + ")",
                                Toast.LENGTH_LONG).show();
                    }
                });
    }

    private void startDownload(PtVideo video, String downloadUrl, String fileName) {
        Context context = fragment.requireContext();
        try {
            String appName = context.getString(R.string.app_name);
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(downloadUrl))
                    .setTitle(video.name.isEmpty() ? appName : video.name)
                    .setDescription(appName)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                    .setAllowedOverMetered(true)
                    .setAllowedOverRoaming(true);

            DownloadManager downloadManager =
                    (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
            if (downloadManager != null) {
                downloadManager.enqueue(request);
                Toast.makeText(context, R.string.download_started, Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(context, R.string.download_failed, Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(context, R.string.download_failed, Toast.LENGTH_SHORT).show();
        }
    }
}
