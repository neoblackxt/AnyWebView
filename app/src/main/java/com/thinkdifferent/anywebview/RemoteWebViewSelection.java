package com.thinkdifferent.anywebview;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

/** The companion app publishes its private choice to the framework when it connects. */
final class RemoteWebViewSelection implements XposedServiceHelper.OnServiceListener {
    private static volatile RemoteWebViewSelection listener;
    private final Context context;
    private volatile XposedService service;

    private RemoteWebViewSelection(Context context) {
        this.context = context.getApplicationContext();
    }

    static synchronized void connect(Context context) {
        if (listener == null) {
            listener = new RemoteWebViewSelection(context);
            XposedServiceHelper.registerListener(listener);
        }
    }

    @Override
    public void onServiceBind(XposedService service) {
        this.service = service;
        // Return the framework's binder delivery before making a call back to it.
        new Thread(() -> WebViewSelection.syncRemote(context), "AnyWebViewSync").start();
    }

    @Override
    public void onServiceDied(XposedService service) {
        if (this.service == service) {
            this.service = null;
        }
    }

    static boolean publish(String selected) {
        XposedService bound = listener == null ? null : listener.service;
        if (bound == null) {
            return false;
        }
        try {
            SharedPreferences.Editor editor = bound.getRemotePreferences(WebViewSelection.GROUP)
                    .edit();
            return (selected == null ? editor.remove(WebViewSelection.KEY)
                    : editor.putString(WebViewSelection.KEY, selected)).commit();
        } catch (RuntimeException error) {
            Log.w("anywebview", "Could not sync the choice to Xposed", error);
            return false;
        }
    }
}
