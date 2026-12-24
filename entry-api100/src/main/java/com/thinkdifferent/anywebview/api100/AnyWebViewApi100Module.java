package com.thinkdifferent.anywebview.api100;

import com.thinkdifferent.anywebview.injector.Logger;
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
        classLoader = param.getClassLoader();
        injector = new WebViewProviderInjector(VIA, logger);
        try {
            log(TAG + ": entry point loaded (via " + VIA + ", framework=" + getFrameworkName()
                    + " " + getFrameworkVersion() + ")");
            Class<?> classSystemImpl = classLoader.loadClass("com.android.server.webkit.SystemImpl");
            Method getWebViewPackages;
            try {
                getWebViewPackages = classSystemImpl.getDeclaredMethod("getWebViewPackages");
            } catch (NoSuchMethodException missingGetter) {
                hookProviderFieldAfterConstruction(classSystemImpl);
                return;
            }
            log(TAG + ": hooking getWebViewPackages");
            hook(getWebViewPackages, GetWebViewPackagesHooker.class);
        } catch (Throwable t) {
            log(TAG + ": failed to hook SystemImpl", t);
        }
    }

    /**
     * Same fallback as the API 101 entry for builds without getWebViewPackages(): rewrite the
     * provider field after SystemImpl construction, and at WebViewUpdateService.onStart() for
     * builds that initialize the field outside the constructor.
     */
    private void hookProviderFieldAfterConstruction(Class<?> classSystemImpl) {
        try {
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
            Method onStart = classLoader.loadClass("com.android.server.webkit.WebViewUpdateService")
                    .getDeclaredMethod("onStart");
            hook(onStart, WebViewServiceOnStartHooker.class);
            log(TAG + ": hooked WebViewUpdateService.onStart before provider registration");
        } catch (Throwable t) {
            log(TAG + ": failed to install provider fallback hooks", t);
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
