package fr.svpro.radiomercure;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import fr.svpro.radiomercure.util.BrowserLinks;
import fr.svpro.radiomercure.util.OplayLinks;

/**
 * Entry point for oplay.radiomercure.fr links tapped in a browser or another app: a replay
 * opens in the player, a channel in the "Émissions" tab, anything else the app can't show
 * (playlists…) goes on to the browser. A trampoline with no UI, so the content always
 * opens in the app's own task rather than inside the caller's.
 */
public class LinkActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Uri data = getIntent().getData();
        String url = data != null ? data.toString() : "";

        Intent main = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (OplayLinks.videoId(url) != null) {
            startActivity(main.putExtra(MainActivity.EXTRA_OPEN_VIDEO_URL, url));
        } else if (OplayLinks.channelName(url) != null) {
            startActivity(main.putExtra(MainActivity.EXTRA_OPEN_CHANNEL, OplayLinks.channelName(url)));
        } else if (!url.isEmpty() && !BrowserLinks.open(this, url)) {
            startActivity(main);
        }
        finish();
    }
}
