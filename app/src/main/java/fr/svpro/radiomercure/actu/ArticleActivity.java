package fr.svpro.radiomercure.actu;

import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.Pattern;

import fr.svpro.radiomercure.MainActivity;
import fr.svpro.radiomercure.R;
import fr.svpro.radiomercure.peertube.PeerTubeApiClient;
import fr.svpro.radiomercure.peertube.PeerTubePlayerActivity;
import fr.svpro.radiomercure.peertube.PtVideo;
import fr.svpro.radiomercure.util.Config;
import fr.svpro.radiomercure.util.OplayLinks;

/**
 * One MercurActu article, rendered from the feed's full HTML in a WebView styled after
 * radiomercure.fr (galleries and the embedded MercurOplay player need a real browser
 * engine). Links to replays/channels open in the app, anything else in the browser.
 */
public class ArticleActivity extends AppCompatActivity {

    public static final String EXTRA_ARTICLE = "extra_article";

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("EEEE d MMMM yyyy 'à' HH'h'mm", Locale.FRENCH);

    /** Site palette (theme radiomercure, style.css :root). */
    private static final String CSS = ""
            + "html{-webkit-text-size-adjust:100%}"
            + "body{margin:0;background:#f6f7fa;color:#3b4658;font-family:sans-serif;font-size:17px;line-height:1.6;overflow-wrap:break-word}"
            + ".hero{display:block;width:100%;height:auto;margin:0 0 18px;box-shadow:0 10px 30px rgba(16,40,80,.10)}"
            + ".wrap{max-width:760px;margin:0 auto;padding:20px 18px 40px}"
            + ".kicker{color:#e05500;font-family:sans-serif-condensed;font-weight:500;text-transform:uppercase;letter-spacing:.18em;font-size:13px}"
            + "h1,h2,h3,h4{font-family:sans-serif-condensed;font-weight:700;color:#14213d;line-height:1.15}"
            + "h1{font-size:28px;margin:.25em 0 .35em}"
            + ".meta{color:#6b7689;font-size:14px;padding-bottom:16px;margin-bottom:18px;border-bottom:1px solid #e3e7ee}"
            + "strong,b{color:#14213d}"
            + "a{color:#10508c}"
            + "img{max-width:100%;height:auto;border-radius:14px}"
            + "figure{margin:1.2em 0}"
            + "figcaption{font-size:13px;color:#6b7689;text-align:center}"
            + ".wp-block-gallery{display:flex;flex-wrap:wrap;gap:8px}"
            + ".wp-block-gallery>figure{margin:0;flex:1 1 calc(50% - 8px)}"
            + ".wp-block-gallery img{width:100%;height:100%;object-fit:cover}"
            + "iframe{max-width:100%;border:0;border-radius:14px}"
            // WordPress embeds: a 16:9 box with an absolutely positioned player inside.
            + "div>iframe[style*=absolute]{width:100%!important;height:100%!important}"
            + "blockquote{margin:1.5em 0;padding:16px 22px;border-left:5px solid #ff6600;background:#fff;border-radius:0 12px 12px 0;font-style:italic}"
            + ".has-text-align-center,.aligncenter{text-align:center}"
            + ".has-rm-orange-color{color:#ff6600!important}"
            + ".has-rm-blue-color{color:#10508c!important}"
            + "mark{background:transparent}"
            // Inline SVGs without explicit size would otherwise fill the whole width.
            + "svg{width:1em;height:1em;vertical-align:-.125em}"
            + ".lightbox-trigger{display:none}"
            // Site buttons (.rm-btn).
            + ".rm-btn{display:inline-flex;align-items:center;gap:.5em;font-family:sans-serif-condensed;font-weight:500;text-transform:uppercase;letter-spacing:.06em;font-size:15px;line-height:1;padding:.85em 1.4em;border-radius:999px;text-decoration:none;color:#fff;background:#10508c}"
            + ".rm-btn--orange{background:#ff6600}"
            // [rm_peertube] shortcode, same rules as the theme.
            + ".rm-pt{margin:2em 0}"
            + ".rm-embed__frame{position:relative;aspect-ratio:16/9;border-radius:12px;overflow:hidden;background:#000;box-shadow:0 10px 30px rgba(16,40,80,.18)}"
            + ".rm-embed__frame iframe{position:absolute;inset:0;width:100%;height:100%;border:0;border-radius:0}"
            + ".rm-pt__facade{position:absolute;inset:0;width:100%;height:100%;border:0;padding:0;background:#0a2f54 center/cover no-repeat;display:flex;align-items:center;justify-content:center}"
            + ".rm-pt__facade::before{content:'';position:absolute;inset:0;background:linear-gradient(180deg,rgba(0,0,0,.05),rgba(0,0,0,.35))}"
            + ".rm-pt__play{position:relative;width:68px;height:68px;border-radius:50%;background:#ff6600;color:#fff;display:flex;align-items:center;justify-content:center;box-shadow:0 0 0 10px rgba(255,102,0,.3),0 10px 30px rgba(0,0,0,.35)}"
            + ".rm-pt__play svg{width:28px;height:28px;margin-left:5px}"
            + ".rm-pt__badge{position:absolute;right:12px;bottom:12px;background:rgba(0,0,0,.75);color:#fff;font-family:sans-serif-condensed;font-size:14px;letter-spacing:.04em;padding:3px 9px;border-radius:6px}"
            + ".rm-pt__badge--live{background:#e0262e;left:12px;top:12px;right:auto;bottom:auto;text-transform:uppercase}"
            + ".rm-pt__caption{display:flex;flex-direction:column;gap:4px;margin-top:14px;text-align:left;font-size:inherit;color:inherit}"
            + ".rm-pt__kicker{font-family:sans-serif-condensed;font-weight:500;text-transform:uppercase;letter-spacing:.14em;font-size:13px;color:#e05500}"
            + ".rm-pt__title{font-family:sans-serif-condensed;font-weight:700;font-size:21px;line-height:1.2;color:#14213d;text-decoration:none}"
            + ".rm-pt__meta{font-size:14px;color:#6b7689}"
            + ".rm-pt__cta{margin:16px 0 0}"
            + ".rm-pt__more{margin-top:22px}"
            + ".rm-pt__more-title{font-family:sans-serif-condensed;font-weight:500;text-transform:uppercase;letter-spacing:.1em;font-size:14px;color:#14213d;margin:0 0 10px}"
            + ".rm-pt__list{list-style:none;margin:0;padding:0;display:grid;grid-template-columns:repeat(auto-fill,minmax(150px,1fr));gap:14px}"
            + ".rm-pt__item{display:flex;flex-direction:column;gap:6px;width:100%;padding:0;border:0;background:none;text-align:left;font:inherit;color:inherit}"
            + ".rm-pt__thumb{position:relative;display:block;aspect-ratio:16/9;border-radius:10px;background:#0a2f54 center/cover no-repeat}"
            + ".rm-pt__thumb .rm-pt__badge{right:6px;bottom:6px;font-size:12px;padding:2px 6px}";

    /**
     * [rm_peertube] previews load the PeerTube player into the page on the site; here a
     * tap opens the replay in the app's own player instead (handled in handleLink).
     */
    private static final String SCRIPT = ""
            + "document.addEventListener('click',function(e){"
            + "var b=e.target.closest('[data-rm-pt-embed]');if(!b)return;"
            + "var m=/\\/videos\\/embed\\/([A-Za-z0-9-]+)/.exec(b.getAttribute('data-rm-pt-embed'));"
            + "if(!m)return;e.preventDefault();"
            + "location.href='" + Config.PEERTUBE_INSTANCE_URL + "/w/'+m[1];});";

    private WebView webView;
    private Article article;
    private View fullscreenView;
    private WebChromeClient.CustomViewCallback fullscreenCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_article);

        article = (Article) getIntent().getSerializableExtra(EXTRA_ARTICLE);
        if (article == null) {
            finish();
            return;
        }

        findViewById(R.id.buttonBack).setOnClickListener(v -> finish());
        findViewById(R.id.buttonShare).setOnClickListener(v -> share());
        findViewById(R.id.buttonOpenSite).setOnClickListener(v -> openInBrowser(article.link));

        webView = findViewById(R.id.webArticle);
        setUpWebView();
        webView.loadDataWithBaseURL(article.link, buildHtml(), "text/html", "utf-8", null);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (fullscreenView != null) {
                    exitFullscreen();
                } else {
                    finish();
                }
            }
        });
    }

    @SuppressLint("SetJavaScriptEnabled") // the embedded PeerTube player needs it
    private void setUpWebView() {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        webView.setBackgroundColor(getColor(R.color.background_light));

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                // Navigation inside the embedded player's iframe stays there.
                if (!request.isForMainFrame()) return false;
                handleLink(request.getUrl().toString());
                return true;
            }
        });

        // Lets the embedded player go fullscreen.
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (fullscreenView != null) {
                    callback.onCustomViewHidden();
                    return;
                }
                fullscreenView = view;
                fullscreenCallback = callback;
                ((FrameLayout) getWindow().getDecorView()).addView(view, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }

            @Override
            public void onHideCustomView() {
                exitFullscreen();
            }
        });
    }

    private void exitFullscreen() {
        if (fullscreenView == null) return;
        ((FrameLayout) getWindow().getDecorView()).removeView(fullscreenView);
        fullscreenView = null;
        if (fullscreenCallback != null) fullscreenCallback.onCustomViewHidden();
        fullscreenCallback = null;
    }

    private String buildHtml() {
        String content = article.contentHtml;
        boolean hero = !article.imageUrl.isEmpty();
        if (hero) {
            // WordPress puts the featured image at the top of the content too: drop that copy.
            content = content.replaceFirst("(?s)^\\s*<p>\\s*<img[^>]*src=\"" + Pattern.quote(article.imageUrl)
                    + "\"[^>]*>\\s*</p>", "");
        }
        if (content.trim().isEmpty()) content = "<p>" + TextUtils.htmlEncode(article.excerpt) + "</p>";

        StringBuilder meta = new StringBuilder();
        if (article.publishedAt > 0) {
            meta.append(DATE_FORMAT.format(Instant.ofEpochMilli(article.publishedAt).atZone(ZoneId.systemDefault())));
        }
        if (!article.author.isEmpty()) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append(getString(R.string.actu_by_author, article.author));
        }

        return "<!doctype html><html lang=\"fr\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<style>" + CSS + "</style></head><body>"
                + "<div class=\"wrap\">"
                + (hero ? "<img class=\"hero\" alt=\"\" src=\"" + TextUtils.htmlEncode(article.imageUrl) + "\">" : "")
                + (article.category.isEmpty() ? "" : "<div class=\"kicker\">" + TextUtils.htmlEncode(article.category) + "</div>")
                + "<h1>" + TextUtils.htmlEncode(article.title) + "</h1>"
                + (meta.length() == 0 ? "" : "<div class=\"meta\">" + TextUtils.htmlEncode(meta.toString()) + "</div>")
                + "<div class=\"content\">" + content + "</div>"
                + "</div><script>" + SCRIPT + "</script></body></html>";
    }

    // --- Links ---------------------------------------------------------------------------

    private void handleLink(String url) {
        String videoId = OplayLinks.videoId(url);
        if (videoId != null) {
            playReplay(videoId, url);
            return;
        }
        String channel = OplayLinks.channelName(url);
        if (channel != null) {
            startActivity(new Intent(this, MainActivity.class)
                    .putExtra(MainActivity.EXTRA_OPEN_CHANNEL, channel)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            return;
        }
        openInBrowser(url);
    }

    private void playReplay(String videoId, String url) {
        Toast.makeText(this, R.string.peertube_resolving_playback, Toast.LENGTH_SHORT).show();
        PeerTubeApiClient.getInstance(this).fetchVideo(videoId, new PeerTubeApiClient.VideoCallback() {
            @Override
            public void onSuccess(PtVideo video) {
                if (isFinishing() || isDestroyed()) return;
                startActivity(new Intent(ArticleActivity.this, PeerTubePlayerActivity.class)
                        .putExtra(PeerTubePlayerActivity.EXTRA_VIDEO, video));
            }

            @Override
            public void onError(String message) {
                if (isFinishing() || isDestroyed()) return;
                openInBrowser(url);
            }
        });
    }

    private void openInBrowser(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException ignored) {
        }
    }

    private void share() {
        Intent shareIntent = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, article.title)
                .putExtra(Intent.EXTRA_TEXT, getString(R.string.share_text_format, article.title, article.link));
        startActivity(Intent.createChooser(shareIntent, getString(R.string.share_chooser_title)));
    }

    // --- Lifecycle: pause the embedded player with the screen ----------------------------

    @Override
    protected void onPause() {
        if (webView != null) webView.onPause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) webView.onResume();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
