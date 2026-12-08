package com.thinkdifferent.anywebview;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;

import java.io.IOException;

final class WebViewSelection {
    private static final Uri LEGACY_URI = Uri.parse("content://com.thinkdifferent.anywebview.selection");
    static final String GROUP = "webview_selection";
    static final String KEY = "selected_package";

    enum Result { APPLIED, APPLIED_LOCALLY, CLEARED, SAVED_FOR_LATER, SAVED_LOCALLY, SAVE_FAILED }

    private WebViewSelection() {}

    private static SharedPreferences preferences(Context context) {
        return context.createDeviceProtectedStorageContext()
                .getSharedPreferences(GROUP, Context.MODE_PRIVATE);
    }

    static String get(Context context) {
        String selected = preferences(context).getString(KEY, null);
        return selected == null || selected.isEmpty() ? null : selected;
    }

    static String readForLegacyHook(Context systemContext) {
        try (Cursor cursor = systemContext.getContentResolver().query(
                LEGACY_URI, null, null, null, null)) {
            return cursor != null && cursor.moveToFirst() ? cursor.getString(0) : null;
        }
    }

    static synchronized void syncRemote(Context context) {
        if (Build.VERSION.SDK_INT >= 26) {
            RemoteWebViewSelection.publish(get(context));
        }
    }

    static synchronized Result set(Context context, String packageName) {
        // A package name is the only variable argument sent to the root shell.
        if (packageName != null && !packageName.matches("[a-zA-Z0-9_]+(?:\\.[a-zA-Z0-9_]+)*")) {
            throw new IllegalArgumentException("Invalid package name");
        }
        SharedPreferences.Editor editor = preferences(context).edit();
        if (packageName == null) {
            editor.remove(KEY);
        } else {
            editor.putString(KEY, packageName);
        }
        if (!editor.commit()) {
            return Result.SAVE_FAILED;
        }
        boolean synced = Build.VERSION.SDK_INT < 26 || RemoteWebViewSelection.publish(packageName);
        if (packageName == null) {
            return synced ? Result.CLEARED : Result.SAVED_LOCALLY;
        }
        Result pending = synced ? Result.SAVED_FOR_LATER : Result.SAVED_LOCALLY;
        try {
            Process process = new ProcessBuilder("su", "-c",
                    "cmd webviewupdate set-webview-implementation " + packageName + " >/dev/null 2>&1")
                    .redirectErrorStream(true)
                    .start();
            try {
                if (process.waitFor() == 0) {
                    return synced ? Result.APPLIED : Result.APPLIED_LOCALLY;
                }
                return pending;
            } finally {
                process.destroy();
            }
        } catch (IOException noSu) {
            return pending;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return pending;
        }
    }
}
