package com.thinkdifferent.anywebview.injector;

import android.content.pm.ApplicationInfo;

/** Shared provider detection for the settings UI and injection logic. */
public final class WebViewPackages {
    private static final String LIBRARY_META_DATA = "com.android.webview.WebViewLibrary";

    private WebViewPackages() {}

    public static boolean isProvider(ApplicationInfo applicationInfo) {
        if (applicationInfo == null || applicationInfo.metaData == null) {
            return false;
        }
        String library = applicationInfo.metaData.getString(LIBRARY_META_DATA);
        return library != null && !library.isEmpty();
    }
}
