package com.thinkdifferent.anywebview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import com.android.server.webkit.SystemImpl;

import org.junit.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.error.XposedFrameworkError;

public class AnyWebViewModuleTest {

    @Test
    public void startupPreferenceFailureStillInstallsProviderHook() throws Exception {
        XposedFrameworkError failure = new XposedFrameworkError("remote preferences unavailable");
        AtomicReference<Throwable> logged = new AtomicReference<>();
        List<Method> hookedMethods = new ArrayList<>();
        XposedInterface framework = (XposedInterface) Proxy.newProxyInstance(
                XposedInterface.class.getClassLoader(), new Class<?>[]{XposedInterface.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getRemotePreferences":
                            throw failure;
                        case "getFrameworkName":
                            return "test";
                        case "getFrameworkVersion":
                            return "1";
                        case "getApiVersion":
                            return 101;
                        case "log":
                            if (args != null && args.length == 4) {
                                logged.set((Throwable) args[3]);
                            }
                            return null;
                        case "hook":
                            return hookBuilder(hookedMethods, (Method) args[0]);
                        default:
                            throw new AssertionError("Unexpected framework call: " + method);
                    }
                });
        AnyWebViewModule module = new AnyWebViewModule();
        module.attachFramework(framework);

        module.onSystemServerStarting(() -> SystemImpl.class.getClassLoader());

        assertEquals(1, hookedMethods.size());
        assertEquals(SystemImpl.class.getDeclaredMethod("getWebViewPackages"), hookedMethods.get(0));
        assertSame(failure, logged.get());
    }

    private static XposedInterface.HookBuilder hookBuilder(List<Method> hookedMethods,
                                                            Method target) {
        return (XposedInterface.HookBuilder) Proxy.newProxyInstance(
                XposedInterface.HookBuilder.class.getClassLoader(),
                new Class<?>[]{XposedInterface.HookBuilder.class},
                (proxy, method, args) -> {
                    if ("intercept".equals(method.getName())) {
                        hookedMethods.add(target);
                        return null;
                    }
                    throw new AssertionError("Unexpected hook builder call: " + method);
                });
    }
}
