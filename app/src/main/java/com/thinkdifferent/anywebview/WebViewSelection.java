package com.thinkdifferent.anywebview;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;

import java.io.IOException;

final class WebViewSelection {
    static final String AUTHORITY = "com.thinkdifferent.anywebview.selection";
    private static final Uri URI = Uri.parse("content://" + AUTHORITY);
    private static final String KEY = "selected_package";

    enum Result { APPLIED, CLEARED, SAVED_FOR_LATER, SAVE_FAILED }

    private WebViewSelection() {}

    private static SharedPreferences preferences(Context context) {
        return context.createDeviceProtectedStorageContext()
                .getSharedPreferences("webview_selection", Context.MODE_PRIVATE);
    }

    static String get(Context context) {
        String selected = preferences(context).getString(KEY, null);
        return selected == null || selected.isEmpty() ? null : selected;
    }

    static String readFromApp(Context systemContext) {
        try (Cursor cursor = systemContext.getContentResolver().query(URI, null, null, null, null)) {
            return cursor != null && cursor.moveToFirst() ? cursor.getString(0) : null;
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
        if (packageName == null) {
            return Result.CLEARED;
        }
        try {
            Process process = new ProcessBuilder("su", "-c",
                    "cmd webviewupdate set-webview-implementation " + packageName + " >/dev/null 2>&1")
                    .redirectErrorStream(true)
                    .start();
            try {
                return process.waitFor() == 0 ? Result.APPLIED : Result.SAVED_FOR_LATER;
            } finally {
                process.destroy();
            }
        } catch (IOException noSu) {
            return Result.SAVED_FOR_LATER;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Result.SAVED_FOR_LATER;
        }
    }
}
