package com.thinkdifferent.anywebview.api100;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.annotations.BeforeInvocation;
import io.github.libxposed.api.annotations.XposedHooker;

@XposedHooker
public final class WebViewServiceOnStartHooker implements XposedInterface.Hooker {

    @BeforeInvocation
    public static void before(XposedInterface.BeforeHookCallback callback) {
        AnyWebViewApi100Module.injector().appendToService(
                callback.getThisObject(), AnyWebViewApi100Module.classLoader());
    }
}
