package com.thinkdifferent.anywebview.injector;

/**
 * Log sink supplied by whichever entry point is active.
 *
 * Each adapter routes to the logging channel of its own API: the libxposed adapters through
 * XposedInterface.log(), the de.robv adapter through android.util.Log. WebViewProviderInjector logs
 * through this interface instead of either one directly, so the shared core stays independent of
 * the framework it runs under.
 */
public interface Logger {

    void d(String message);

    void w(String message);

    void e(String message, Throwable t);
}
