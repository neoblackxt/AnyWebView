package com.thinkdifferent.anywebview.api100;

import com.thinkdifferent.anywebview.injector.Logger;
import com.thinkdifferent.anywebview.injector.StartupChoiceTarget;
import com.thinkdifferent.anywebview.injector.WebViewProviderInjector;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * Entry point for annotation-style libxposed API 100 frameworks, listed in
 * META-INF/xposed/java_init.list alongside the API 101 entry.
 *
 * API 100 frameworks (official LSPosed v1.9.x, JingMatrix LSPosed v1.11.x) ignore assets/xposed_init
 * whenever java_init.list is non-empty and instantiate each listed class through
 * (XposedInterface, ModuleLoadedParam), logging and skipping classes that lack that constructor.
 * API 101+ frameworks look for a no-arg constructor instead and skip this class. At most one
 * libxposed entry point therefore runs in any given framework.
 *
 * API 100 delivers onSystemServerLoaded from a startBootstrapServices before-hook, before
 * WebViewUpdateService is constructed, and passes system_server's class loader.
 */
public class AnyWebViewApi100Module extends XposedModule {

    private static final String TAG = "anywebview";
    private static final String VIA = "libxposed-api100";

    // Hooker callbacks are static methods on classes the framework invokes, so per-process state
    // lives in static fields. onSystemServerLoaded is only delivered for system_server.
    private static WebViewProviderInjector injector;
    private static ClassLoader classLoader;
    private static Field providerField;
    private static AnyWebViewApi100Module self;
    private static boolean appendFieldAtStartup;
    private static String startupSelected;
    private static volatile StartupChoiceTarget pendingChoice;
    private static boolean installed;

    public AnyWebViewApi100Module(XposedInterface base, XposedModuleInterface.ModuleLoadedParam param) {
        super(base, param);
    }

    /** Routes through API 100 XposedInterface.log(String), the logging channel API 100 defines. */
    private final Logger logger = new Logger() {
        @Override
        public void d(String message) {
            AnyWebViewApi100Module.this.log(TAG + ": " + message);
        }

        @Override
        public void w(String message) {
            AnyWebViewApi100Module.this.log(TAG + ": " + message);
        }

        @Override
        public void e(String message, Throwable t) {
            AnyWebViewApi100Module.this.log(TAG + ": " + message, t);
        }
    };

    @Override
    public void onSystemServerLoaded(XposedModuleInterface.SystemServerLoadedParam param) {
        if (installed) {
            return;
        }
        if (param.getClassLoader() == null) {
            log(TAG + ": onSystemServerLoaded gave a null class loader, nothing hooked");
            return;
        }
        installed = true;
        self = this;
        classLoader = param.getClassLoader();
        injector = new WebViewProviderInjector(VIA, logger);
        final String selected = readStartupSelection();
        try {
            log(TAG + ": entry point loaded (via " + VIA + ", framework=" + getFrameworkName()
                    + " " + getFrameworkVersion() + ")");
            Class<?> classSystemImpl = classLoader.loadClass("com.android.server.webkit.SystemImpl");
            Method getWebViewPackages;
            try {
                getWebViewPackages = classSystemImpl.getDeclaredMethod("getWebViewPackages");
            } catch (NoSuchMethodException missingGetter) {
                hookProviderFieldAfterConstruction(classSystemImpl);
                hookServiceStartup(true, selected);
                return;
            }
            log(TAG + ": hooking getWebViewPackages");
            hook(getWebViewPackages, GetWebViewPackagesHooker.class);
            hookServiceStartup(false, selected);
        } catch (Throwable t) {
            log(TAG + ": failed to hook SystemImpl", t);
        }
    }

    private String readStartupSelection() {
        try {
            String value = getRemotePreferences(WebViewProviderInjector.SELECTION_PREFS_GROUP)
                    .getString(WebViewProviderInjector.SELECTION_PREFS_KEY, null);
            return value != null && !value.isEmpty() ? value : null;
        } catch (Throwable t) {
            log(TAG + ": could not read the saved WebView choice", t);
            return null;
        }
    }

    private void hookServiceStartup(boolean usesProviderField, String selected) {
        appendFieldAtStartup = usesProviderField;
        startupSelected = selected;
        boolean hasChoice = selected != null && !selected.isEmpty();
        Method onStart;
        try {
            onStart = classLoader.loadClass("com.android.server.webkit.WebViewUpdateService")
                    .getDeclaredMethod("onStart");
        } catch (ReflectiveOperationException | SecurityException e) {
            logger.w(VIA + ": could not hook WebViewUpdateService.onStart (" + e + ");"
                    + " skipping onStart startup tasks (appendField=" + usesProviderField
                    + ", hasSavedChoice=" + hasChoice + ")");
            return;
        }
        hook(onStart, WebViewServiceOnStartHooker.class);
        log(TAG + ": hooked WebViewUpdateService.onStart (appendField=" + usesProviderField
                + ", hasSavedChoice=" + hasChoice + ")");
    }

    /** Same fallback as the API 101 entry for builds without getWebViewPackages(). */
    private void hookProviderFieldAfterConstruction(Class<?> classSystemImpl)
            throws ReflectiveOperationException {
        providerField = injector.findProviderPackagesField(classSystemImpl, classLoader);
        if (providerField == null) {
            log(TAG + ": getWebViewPackages missing and no unambiguous provider field"
                    + " to rewrite, nothing hooked");
            return;
        }
        Constructor<?>[] constructors = classSystemImpl.getDeclaredConstructors();
        log(TAG + ": getWebViewPackages missing, hooking " + constructors.length
                + " SystemImpl constructor(s), rewriting " + providerField.getName());
        for (Constructor<?> constructor : constructors) {
            hook(constructor, SystemImplConstructorHooker.class);
        }
    }

    /** Called by WebViewServiceOnStartHooker before WebViewUpdateService.onStart() proceeds. */
    static void onWebViewServiceOnStart(Object service) {
        if (appendFieldAtStartup) {
            injector.appendToService(service, classLoader);
        }
        String selected = startupSelected;
        if (selected != null && !selected.isEmpty()) {
            try {
                StartupChoiceTarget choice = new StartupChoiceTarget(injector, service,
                        classLoader, selected);
                if (self != null) {
                    self.hook(choice.method(), PreferredChoiceHooker.class);
                    pendingChoice = choice;
                }
            } catch (Throwable t) {
                pendingChoice = null;
                if (self != null) {
                    self.log(TAG + ": could not hook the initial WebView choice", t);
                }
            }
        }
    }

    /** Called by PreferredChoiceHooker before findPreferredWebViewPackage() proceeds. */
    static void onPreferredChoiceCall(Object thisObject) {
        StartupChoiceTarget choice = pendingChoice;
        if (choice != null) {
            choice.beforeInvoke(thisObject);
        }
    }

    static WebViewProviderInjector injector() {
        return injector;
    }

    static ClassLoader classLoader() {
        return classLoader;
    }

    static Field providerField() {
        return providerField;
    }
}
