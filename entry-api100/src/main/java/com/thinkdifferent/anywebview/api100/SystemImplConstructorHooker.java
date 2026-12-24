package com.thinkdifferent.anywebview.api100;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.annotations.AfterInvocation;
import io.github.libxposed.api.annotations.XposedHooker;

@XposedHooker
public final class SystemImplConstructorHooker implements XposedInterface.Hooker {

    @AfterInvocation
    public static void after(XposedInterface.AfterHookCallback callback) {
        if (callback.getThrowable() != null || callback.getThisObject() == null) {
            return;
        }
        AnyWebViewApi100Module.injector().appendToField(
                callback.getThisObject(), AnyWebViewApi100Module.providerField(),
                AnyWebViewApi100Module.classLoader());
    }
}
