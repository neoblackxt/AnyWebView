package com.thinkdifferent.anywebview.api100;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import io.github.libxposed.api.XposedInterface;

public class Api100StartupHookTest {

    @Test
    public void missingOnStartKeepsGetterHookAndLogsSpecificWarning() throws Exception {
        resetStaticState();
        try {
            List<String> logs = new ArrayList<>();
            List<String> hookedSignatures = new ArrayList<>();
            XposedInterface base = proxyBase(logs, hookedSignatures);

            AnyWebViewApi100Module module = new AnyWebViewApi100Module(base, null);
            ClassLoader loader = new ClassLoader(getClass().getClassLoader()) {
                @Override
                public Class<?> loadClass(String name) throws ClassNotFoundException {
                    if ("com.android.server.webkit.SystemImpl".equals(name)) {
                        return SystemImplWithGetter.class;
                    }
                    if ("com.android.server.webkit.WebViewUpdateService".equals(name)) {
                        return ServiceWithoutOnStart.class;
                    }
                    return super.loadClass(name);
                }
            };

            module.onSystemServerLoaded(() -> loader);

            assertEquals(1, hookedSignatures.size());
            assertEquals("getWebViewPackages->" + GetWebViewPackagesHooker.class.getName(),
                    hookedSignatures.get(0));

            boolean sawSpecificWarning = false;
            boolean sawGenericFailure = false;
            for (String line : logs) {
                if (line.contains("could not hook WebViewUpdateService.onStart")
                        && line.contains("appendField=false")
                        && line.contains("hasSavedChoice=true")) {
                    sawSpecificWarning = true;
                }
                if (line.contains("failed to hook SystemImpl")) {
                    sawGenericFailure = true;
                }
            }
            assertTrue("Expected specific onStart warning, logs=" + logs, sawSpecificWarning);
            assertFalse("Generic SystemImpl failure must not be logged, logs=" + logs,
                    sawGenericFailure);
        } finally {
            resetStaticState();
        }
    }

    private static void resetStaticState() throws Exception {
        setStaticField("installed", false);
        setStaticField("pendingChoice", null);
        setStaticField("injector", null);
        setStaticField("classLoader", null);
        setStaticField("providerField", null);
        setStaticField("self", null);
        setStaticField("appendFieldAtStartup", false);
        setStaticField("startupSelected", null);
    }

    public static final class SystemImplWithGetter {
        public Object[] getWebViewPackages() {
            return new Object[0];
        }
    }

    public static final class ServiceWithoutOnStart {
        public void otherMethod() {
        }
    }

    private static XposedInterface proxyBase(List<String> logs, List<String> hookedSignatures) {
        return (XposedInterface) Proxy.newProxyInstance(
                XposedInterface.class.getClassLoader(), new Class<?>[]{XposedInterface.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getFrameworkName":
                            return "test";
                        case "getFrameworkVersion":
                            return "1";
                        case "getRemotePreferences":
                            return preferences();
                        case "log":
                            if (args != null && args.length > 0 && args[0] instanceof String) {
                                logs.add((String) args[0]);
                            }
                            return null;
                        case "hook":
                            Member origin = (Member) args[0];
                            Class<?> hooker = (Class<?>) args[1];
                            hookedSignatures.add(origin.getName() + "->" + hooker.getName());
                            return null;
                        default:
                            throw new AssertionError("Unexpected framework call: " + method);
                    }
                });
    }

    private static SharedPreferences preferences() {
        return (SharedPreferences) Proxy.newProxyInstance(
                SharedPreferences.class.getClassLoader(),
                new Class<?>[]{SharedPreferences.class},
                (proxy, method, args) -> {
                    if ("getString".equals(method.getName())) {
                        return "com.android.webview";
                    }
                    throw new AssertionError("Unexpected SharedPreferences call: " + method);
                });
    }

    private static void setStaticField(String name, Object value) throws Exception {
        Field field = AnyWebViewApi100Module.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }
}
