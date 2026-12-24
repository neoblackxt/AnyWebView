package com.thinkdifferent.anywebview;

import com.thinkdifferent.anywebview.injector.WebViewProviderInjector;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import java.io.IOException;
import java.util.function.IntSupplier;

final class WebViewSelection {
    static final String GROUP = WebViewProviderInjector.SELECTION_PREFS_GROUP;
    static final String KEY = WebViewProviderInjector.SELECTION_PREFS_KEY;

    // Upper bound for waiting on root manager prompts; prevents a blocked UI worker forever.
    private static final long SU_TIMEOUT_MS = 30_000L;
    private static final long SU_POLL_MS = 200L;

    enum Result { APPLIED, APPLIED_LOCALLY, CLEARED, ROOT_FAILED, SAVE_FAILED }

    private WebViewSelection() {}

    private static SharedPreferences preferences(Context context) {
        return context.createDeviceProtectedStorageContext()
                .getSharedPreferences(GROUP, Context.MODE_PRIVATE);
    }

    static String get(Context context) {
        String selected = preferences(context).getString(KEY, null);
        return selected == null || selected.isEmpty() ? null : selected;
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
        boolean isReset = packageName == null;
        boolean rootApplied = isReset || runRootSwitch(packageName);
        return outcomeFor(isReset, synced, rootApplied);
    }

    /**
     * Maps the outcome to a message category. When su does not get root for a package switch,
     * always reports ROOT_FAILED without distinguishing missing, hidden, refused, or timed-out su.
     */
    static Result outcomeFor(boolean isReset, boolean synced, boolean rootApplied) {
        if (!isReset && !rootApplied) {
            return Result.ROOT_FAILED;
        }
        if (isReset) {
            return Result.CLEARED;
        }
        return synced ? Result.APPLIED : Result.APPLIED_LOCALLY;
    }

    private static boolean runRootSwitch(String packageName) {
        Process process = null;
        try {
            process = new ProcessBuilder("su", "-c",
                    "cmd webviewupdate set-webview-implementation " + packageName + " >/dev/null 2>&1")
                    .redirectErrorStream(true)
                    .start();
            final Process running = process;
            return waitForExit(running::exitValue, SU_TIMEOUT_MS, SU_POLL_MS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        } catch (IOException noSuOrHidden) {
            return false;
        } finally {
            if (process != null) {
                process.destroy();
            }
        }
    }

    /**
     * Polls until exitProbe returns an exit code or timeoutMs elapses, without Process.waitFor(long,
     * TimeUnit) (which requires API 26 while minSdk is 24). exitProbe throws
     * IllegalThreadStateException while the process is still running. Timeout returns false.
     */
    static boolean waitForExit(IntSupplier exitProbe, long timeoutMs, long pollMs)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (true) {
            try {
                return exitProbe.getAsInt() == 0;
            } catch (IllegalThreadStateException stillRunning) {
                long remaining = deadline - System.currentTimeMillis();
                if (remaining <= 0) {
                    return false;
                }
                Thread.sleep(Math.min(pollMs, remaining));
            }
        }
    }
}
