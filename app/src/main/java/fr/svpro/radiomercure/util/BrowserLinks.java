package fr.svpro.radiomercure.util;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;

import java.util.List;

/**
 * Opens a link outside the app. The app handles oplay.radiomercure.fr links itself (deep
 * links), so a plain ACTION_VIEW on one would come straight back here - and loop when it is
 * a fallback for a link the app couldn't open. The browser is therefore picked explicitly.
 */
public final class BrowserLinks {

    private BrowserLinks() {
    }

    /** @return false if nothing can open the link */
    public static boolean open(Context context, String url) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addCategory(Intent.CATEGORY_BROWSABLE);
        String browser = otherHandler(context, url);
        if (browser != null) intent.setPackage(browser);
        if (!(context instanceof android.app.Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException e) {
            return false;
        }
    }

    /**
     * Package to open {@code url} with when the app itself could take it: the default
     * browser, else any other app that can. Null when the link isn't ours (normal resolution
     * applies).
     */
    private static String otherHandler(Context context, String url) {
        PackageManager pm = context.getPackageManager();
        String self = context.getPackageName();
        Intent link = new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE);
        List<ResolveInfo> handlers = pm.queryIntentActivities(link, 0);
        boolean ours = false;
        for (ResolveInfo ri : handlers) {
            if (self.equals(ri.activityInfo.packageName)) ours = true;
        }
        if (!ours) return null;

        // The default browser: what a link to a site the app doesn't claim resolves to.
        Intent probe = new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.org/"))
                .addCategory(Intent.CATEGORY_BROWSABLE);
        ResolveInfo def = pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY);
        if (def != null && def.activityInfo != null) {
            String pkg = def.activityInfo.packageName;
            // "android" is the chooser: no default browser set.
            if (!"android".equals(pkg) && !self.equals(pkg)) return pkg;
        }
        for (ResolveInfo ri : handlers) {
            if (!self.equals(ri.activityInfo.packageName)) return ri.activityInfo.packageName;
        }
        for (ResolveInfo ri : pm.queryIntentActivities(probe, 0)) {
            if (!self.equals(ri.activityInfo.packageName)) return ri.activityInfo.packageName;
        }
        return null;
    }
}
