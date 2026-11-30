package fr.svpro.radiomercure.util;

import android.content.Context;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.URLSpan;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.noties.markwon.Markwon;
import io.noties.markwon.SoftBreakAddsNewLinePlugin;
import io.noties.markwon.linkify.LinkifyPlugin;

/**
 * Renders the Markdown of PeerTube descriptions (channels, videos) like the PeerTube web
 * client does: bold/italic, links, lists, headings, and a single line break is a line
 * break (PeerTube renders with markdown-it's {@code breaks: true}); bare URLs are linked.
 */
public final class Markdown {

    /**
     * French phone numbers, as written in support/description texts: 0X or +33 X, then four
     * pairs of digits, optionally separated by spaces, dots or dashes ("06 59 04 71 49").
     * Android's own Linkify misses these spaced formats.
     */
    private static final Pattern FRENCH_PHONE = Pattern.compile(
            "(?<![\\d+])(?:\\+33[\\s.-]?|0)[1-9](?:[\\s.-]?\\d{2}){4}(?!\\d)");

    private static volatile Markwon markwon;

    private Markdown() {
    }

    private static Markwon get(Context context) {
        if (markwon == null) {
            synchronized (Markdown.class) {
                if (markwon == null) {
                    markwon = Markwon.builder(context.getApplicationContext())
                            .usePlugin(SoftBreakAddsNewLinePlugin.create())
                            .usePlugin(LinkifyPlugin.create())
                            .build();
                }
            }
        }
        return markwon;
    }

    /** Rendered text for a non-interactive view (e.g. a list row whose tap opens something else). */
    @NonNull
    public static Spanned render(Context context, String markdown) {
        if (markdown == null || markdown.trim().isEmpty()) return new SpannableStringBuilder();
        return trimTrailing(get(context).toMarkdown(markdown.replace("\r\n", "\n")));
    }

    public interface LinkHandler {
        void onLinkClick(String url);
    }

    /** Renders into the view with clickable links, each routed through {@code handler}. */
    public static void setTo(TextView view, String markdown, LinkHandler handler) {
        SpannableStringBuilder text = new SpannableStringBuilder(render(view.getContext(), markdown));
        for (URLSpan span : text.getSpans(0, text.length(), URLSpan.class)) {
            int start = text.getSpanStart(span);
            int end = text.getSpanEnd(span);
            String url = span.getURL();
            text.removeSpan(span);
            text.setSpan(new ClickableSpan() {
                @Override
                public void onClick(@NonNull View widget) {
                    handler.onLinkClick(url);
                }
            }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        linkPhoneNumbers(text, handler);
        view.setText(text);
        view.setMovementMethod(LinkMovementMethod.getInstance());
    }

    /** Makes French phone numbers not already inside a link open the dialer ("tel:" URL). */
    private static void linkPhoneNumbers(SpannableStringBuilder text, LinkHandler handler) {
        Matcher m = FRENCH_PHONE.matcher(text);
        while (m.find()) {
            if (text.getSpans(m.start(), m.end(), ClickableSpan.class).length > 0) continue;
            String tel = "tel:" + m.group().replaceAll("[\\s.-]", "");
            text.setSpan(new ClickableSpan() {
                @Override
                public void onClick(@NonNull View widget) {
                    handler.onLinkClick(tel);
                }
            }, m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    /** Markwon ends blocks with newlines, which would leave a blank line under the text. */
    private static Spanned trimTrailing(Spanned text) {
        int end = text.length();
        while (end > 0 && Character.isWhitespace(text.charAt(end - 1))) end--;
        return end == text.length() ? text : new SpannableStringBuilder(text, 0, end);
    }
}
