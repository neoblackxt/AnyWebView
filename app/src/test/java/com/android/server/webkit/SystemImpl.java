package com.android.server.webkit;

import android.webkit.WebViewProviderInfo;

/** JVM fixture for the system_server class loaded by the API 101 entry point. */
public final class SystemImpl {
    public WebViewProviderInfo[] getWebViewPackages() {
        return new WebViewProviderInfo[0];
    }
}
