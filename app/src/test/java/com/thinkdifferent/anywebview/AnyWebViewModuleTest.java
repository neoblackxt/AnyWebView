package com.thinkdifferent.anywebview;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicReference;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.error.XposedFrameworkError;

public class AnyWebViewModuleTest {

    @Test
    public void startupSelectionFallsBackWhenFrameworkThrowsError() throws Exception {
        XposedFrameworkError failure = new XposedFrameworkError("remote preferences unavailable");
        AtomicReference<Throwable> logged = new AtomicReference<>();
        XposedInterface framework = (XposedInterface) Proxy.newProxyInstance(
                XposedInterface.class.getClassLoader(), new Class<?>[]{XposedInterface.class},
                (proxy, method, args) -> {
                    if ("getRemotePreferences".equals(method.getName())) {
                        throw failure;
                    }
                    if ("log".equals(method.getName())) {
                        if (args != null && args.length == 4) {
                            logged.set((Throwable) args[3]);
                        }
                        return null;
                    }
                    throw new AssertionError("Unexpected framework call: " + method);
                });
        AnyWebViewModule module = new AnyWebViewModule();
        module.attachFramework(framework);
        Method read = AnyWebViewModule.class.getDeclaredMethod("readStartupSelection");
        read.setAccessible(true);

        assertNull(read.invoke(module));
        assertSame(failure, logged.get());
    }
}
