package com.thinkdifferent.anywebview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;
import android.webkit.WebViewProviderInfo;

import com.android.server.webkit.SystemImpl;

import org.junit.Test;

import java.lang.reflect.Executable;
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
        List<Executable> hooked = new ArrayList<>();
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
                            return hookBuilder(hooked, (Executable) args[0]);
                        default:
                            throw new AssertionError("Unexpected framework call: " + method);
                    }
                });
        AnyWebViewModule module = new AnyWebViewModule();
        module.attachFramework(framework);

        module.onSystemServerStarting(() -> SystemImpl.class.getClassLoader());

        assertEquals(1, hooked.size());
        assertEquals(SystemImpl.class.getDeclaredMethod("getWebViewPackages"), hooked.get(0));
        assertSame(failure, logged.get());
    }

    @Test
    public void missingOnStartOnFallbackKeepsConstructorHooksAndWarns() throws Exception {
        FrameworkLog log = new FrameworkLog(null);
        XposedInterface framework = log.proxy();

        ClassLoader loader = new MappingClassLoader(
                NoGetterSystemImpl.class, ServiceWithoutOnStart.class);
        AnyWebViewModule module = new AnyWebViewModule();
        module.attachFramework(framework);

        module.onSystemServerStarting(() -> loader);

        assertEquals(1, log.hooked.size());
        assertTrue(log.hooked.get(0) instanceof java.lang.reflect.Constructor);
        assertEquals(NoGetterSystemImpl.class.getDeclaredConstructors()[0], log.hooked.get(0));
        assertTrue(log.hasWarningContaining(
                "libxposed: could not hook WebViewUpdateService.onStart", "appendField=true",
                "restoreChoice=false"));
        assertFalse(log.hasMessageContaining("failed to hook SystemImpl"));
        assertTrue(log.errors.isEmpty());
    }

    @Test
    public void missingOnStartWithSavedChoiceKeepsGetterHookAndWarns() throws Exception {
        FrameworkLog log = new FrameworkLog("com.android.webview");
        XposedInterface framework = log.proxy();

        ClassLoader loader = new MappingClassLoader(
                SystemImpl.class, ServiceWithoutOnStart.class);
        AnyWebViewModule module = new AnyWebViewModule();
        module.attachFramework(framework);

        module.onSystemServerStarting(() -> loader);

        assertEquals(1, log.hooked.size());
        assertEquals(SystemImpl.class.getDeclaredMethod("getWebViewPackages"), log.hooked.get(0));
        assertTrue(log.hasWarningContaining(
                "libxposed: could not hook WebViewUpdateService.onStart", "appendField=false",
                "restoreChoice=true"));
        assertFalse(log.hasMessageContaining("failed to hook SystemImpl"));
        assertTrue(log.errors.isEmpty());
    }

    public static final class NoGetterSystemImpl {
        private WebViewProviderInfo[] mWebViewProviderPackages;
    }

    public static final class ServiceWithoutOnStart {
        public void otherMethod() {
        }
    }

    private static final class MappingClassLoader extends ClassLoader {
        private final Class<?> systemImplClass;
        private final Class<?> serviceClass;

        MappingClassLoader(Class<?> systemImplClass, Class<?> serviceClass) {
            super(AnyWebViewModuleTest.class.getClassLoader());
            this.systemImplClass = systemImplClass;
            this.serviceClass = serviceClass;
        }

        @Override
        public Class<?> loadClass(String name) throws ClassNotFoundException {
            if ("com.android.server.webkit.SystemImpl".equals(name)) {
                return systemImplClass;
            }
            if ("com.android.server.webkit.WebViewUpdateService".equals(name)) {
                return serviceClass;
            }
            return super.loadClass(name);
        }
    }

    private static final class FrameworkLog {
        private static final int WARN_PRIORITY = 5;

        private final String selectedChoice;
        final List<Executable> hooked = new ArrayList<>();
        final List<String> messages = new ArrayList<>();
        final List<Integer> priorities = new ArrayList<>();
        final List<String> errors = new ArrayList<>();

        FrameworkLog(String selectedChoice) {
            this.selectedChoice = selectedChoice;
        }

        boolean hasWarningContaining(String... parts) {
            for (int i = 0; i < messages.size(); i++) {
                if (priorities.get(i) != WARN_PRIORITY) {
                    continue;
                }
                String msg = messages.get(i);
                boolean all = true;
                for (String part : parts) {
                    if (!msg.contains(part)) {
                        all = false;
                        break;
                    }
                }
                if (all) {
                    return true;
                }
            }
            return false;
        }

        boolean hasMessageContaining(String part) {
            for (String msg : messages) {
                if (msg.contains(part)) {
                    return true;
                }
            }
            return false;
        }

        XposedInterface proxy() {
            return (XposedInterface) Proxy.newProxyInstance(
                    XposedInterface.class.getClassLoader(), new Class<?>[]{XposedInterface.class},
                    (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "getRemotePreferences":
                                return preferences();
                            case "getFrameworkName":
                                return "test";
                            case "getFrameworkVersion":
                                return "1";
                            case "getApiVersion":
                                return 101;
                            case "log":
                                recordLog(args);
                                return null;
                            case "hook":
                                return hookBuilder(hooked, (Executable) args[0]);
                            default:
                                throw new AssertionError("Unexpected framework call: " + method);
                        }
                    });
        }

        private SharedPreferences preferences() {
            return (SharedPreferences) Proxy.newProxyInstance(
                    SharedPreferences.class.getClassLoader(),
                    new Class<?>[]{SharedPreferences.class},
                    (proxy, method, args) -> {
                        if ("getString".equals(method.getName())) {
                            return selectedChoice != null ? selectedChoice : args[1];
                        }
                        throw new AssertionError("Unexpected SharedPreferences call: " + method);
                    });
        }

        private void recordLog(Object[] args) {
            Integer priority = null;
            String text = null;
            Throwable failure = null;
            for (Object arg : args) {
                if (arg instanceof Integer) {
                    priority = (Integer) arg;
                } else if (arg instanceof String && !"anywebview".equals(arg)) {
                    text = (String) arg;
                } else if (arg instanceof Throwable) {
                    failure = (Throwable) arg;
                }
            }
            if (text != null) {
                messages.add(text);
                priorities.add(priority);
            }
            if (failure != null && priority != null && priority >= WARN_PRIORITY + 1) {
                errors.add(text);
            }
        }
    }

    private static XposedInterface.HookBuilder hookBuilder(List<Executable> hooked,
                                                           Executable target) {
        return (XposedInterface.HookBuilder) Proxy.newProxyInstance(
                XposedInterface.HookBuilder.class.getClassLoader(),
                new Class<?>[]{XposedInterface.HookBuilder.class},
                (proxy, method, args) -> {
                    if ("intercept".equals(method.getName())) {
                        hooked.add(target);
                        return null;
                    }
                    throw new AssertionError("Unexpected hook builder call: " + method);
                });
    }
}
