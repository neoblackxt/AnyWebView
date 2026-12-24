package com.thinkdifferent.anywebview.injector;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Per-service startup-choice hook state shared by the libxposed entry points.
 *
 * Resolves findPreferredWebViewPackage() on WebViewUpdateServiceImpl (or on its mWebViewUpdater
 * field on builds that keep it there) and applies the saved choice once, before the first real
 * invocation on the matching updater instance, so Android's own selection picks it up.
 * Holds no Xposed API types; each entry point only registers method() with its own hook API.
 */
public final class StartupChoiceTarget {

    private final WebViewProviderInjector injector;
    private final Object service;
    private final Object impl;
    private final ClassLoader classLoader;
    private final String selected;
    private final Object updater;
    private final Method method;
    private final AtomicBoolean pending = new AtomicBoolean(true);

    public StartupChoiceTarget(WebViewProviderInjector injector, Object service,
                               ClassLoader classLoader, String selected)
            throws ReflectiveOperationException {
        this.injector = injector;
        this.service = service;
        this.classLoader = classLoader;
        this.selected = selected;
        Object resolvedImpl = WebViewProviderInjector.getField(service, "mImpl");
        this.impl = resolvedImpl;
        Object target = resolvedImpl;
        Method findPreferred;
        try {
            findPreferred = target.getClass().getDeclaredMethod("findPreferredWebViewPackage");
        } catch (NoSuchMethodException olderAndroid) {
            target = WebViewProviderInjector.getField(resolvedImpl, "mWebViewUpdater");
            findPreferred = target.getClass().getDeclaredMethod("findPreferredWebViewPackage");
        }
        this.updater = target;
        this.method = findPreferred;
    }

    public Method method() {
        return method;
    }

    /** Invoked before the hooked method proceeds; applies the choice at most once on this target. */
    public void beforeInvoke(Object thisObject) {
        if (thisObject == updater && pending.compareAndSet(true, false)) {
            injector.useStartupSelection(service, impl, classLoader, selected);
        }
    }
}
