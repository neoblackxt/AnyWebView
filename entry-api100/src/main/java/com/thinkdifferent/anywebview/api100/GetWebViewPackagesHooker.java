package com.thinkdifferent.anywebview.api100;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.annotations.AfterInvocation;
import io.github.libxposed.api.annotations.XposedHooker;

@XposedHooker
public final class GetWebViewPackagesHooker implements XposedInterface.Hooker {

    @AfterInvocation
    public static void after(XposedInterface.AfterHookCallback callback) {
        if (callback.getThrowable() != null) {
            return;
        }
        Object merged = AnyWebViewApi100Module.injector().appendTo(
                callback.getThisObject(), callback.getResult(), AnyWebViewApi100Module.classLoader());
        if (merged != null) {
            callback.setResult(merged);
        }
    }
}
