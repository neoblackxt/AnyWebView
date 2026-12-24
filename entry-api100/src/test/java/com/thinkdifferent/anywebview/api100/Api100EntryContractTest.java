package com.thinkdifferent.anywebview.api100;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.thinkdifferent.anywebview.injector.Logger;
import com.thinkdifferent.anywebview.injector.WebViewProviderInjector;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;
import io.github.libxposed.api.annotations.AfterInvocation;
import io.github.libxposed.api.annotations.BeforeInvocation;
import io.github.libxposed.api.annotations.XposedHooker;

/**
 * Verifies the dual-entry dispatch contract and the hooker method format checked by
 * LSPosed's LSPosedBridge.doHook() without needing a framework runtime.
 */
public class Api100EntryContractTest {

    @Test
    public void entryHasApi100ConstructorAndNoNoArgConstructor() throws Exception {
        assertTrue(XposedModule.class.isAssignableFrom(AnyWebViewApi100Module.class));
        assertNotNull(AnyWebViewApi100Module.class.getConstructor(
                XposedInterface.class, XposedModuleInterface.ModuleLoadedParam.class));
        try {
            AnyWebViewApi100Module.class.getConstructor();
            fail("API 100 entry must not expose a no-arg constructor, or API 101 frameworks would load both");
        } catch (NoSuchMethodException expected) {
            // Expected: API 101 frameworks skip this class.
        }
    }

    @Test
    public void hookerClassesMatchDoHookValidationRules() {
        Class<?>[] hookers = {
                GetWebViewPackagesHooker.class,
                SystemImplConstructorHooker.class,
                WebViewServiceOnStartHooker.class,
                PreferredChoiceHooker.class,
        };
        for (Class<?> hooker : hookers) {
            assertNotNull(hooker.getName(), hooker.getAnnotation(XposedHooker.class));
            Method before = null;
            Method after = null;
            for (Method m : hooker.getDeclaredMethods()) {
                if (m.getAnnotation(BeforeInvocation.class) != null) {
                    assertTrue(before == null);
                    before = m;
                }
                if (m.getAnnotation(AfterInvocation.class) != null) {
                    assertTrue(after == null);
                    after = m;
                }
            }
            assertTrue(hooker.getName(), before != null || after != null);
            if (before != null) {
                int mods = before.getModifiers();
                assertTrue(Modifier.isPublic(mods) && Modifier.isStatic(mods));
                Class<?>[] p = before.getParameterTypes();
                assertTrue(p.length == 0 || (p.length == 1 && p[0] == XposedInterface.BeforeHookCallback.class));
            }
            if (after != null) {
                int mods = after.getModifiers();
                assertTrue(Modifier.isPublic(mods) && Modifier.isStatic(mods));
                assertEquals(void.class, after.getReturnType());
                Class<?>[] p = after.getParameterTypes();
                assertTrue(p.length == 0 || (p.length == 1 && p[0] == XposedInterface.AfterHookCallback.class));
            }
        }
    }

    @Test
    public void hookersDoNotOverwriteResultsOnErrorOrEmptyMerge() throws Exception {
        Field f = AnyWebViewApi100Module.class.getDeclaredField("injector");
        f.setAccessible(true);
        f.set(null, new WebViewProviderInjector("test", new Logger() {
            @Override public void d(String message) { }
            @Override public void w(String message) { }
            @Override public void e(String message, Throwable t) { }
        }));

        RecordingCallback errorCb = new RecordingCallback();
        errorCb.throwable = new RuntimeException("boom");
        GetWebViewPackagesHooker.after(errorCb);
        assertFalse(errorCb.setResultCalled);

        RecordingCallback nullStockCb = new RecordingCallback();
        nullStockCb.result = null;
        GetWebViewPackagesHooker.after(nullStockCb);
        // appendTo() returns null for null stockProviders, so the original result is left untouched.
        assertFalse(nullStockCb.setResultCalled);

        SystemImplConstructorHooker.after(new RecordingCallback()); // null thisObject is a no-op
    }

    private static final class RecordingCallback implements XposedInterface.AfterHookCallback {
        Object result;
        Throwable throwable;
        boolean setResultCalled;

        @Override public Member getMember() { return null; }
        @Override public Object getThisObject() { return null; }
        @Override public Object[] getArgs() { return new Object[0]; }
        @Override public Object getResult() { return result; }
        @Override public Throwable getThrowable() { return throwable; }
        @Override public boolean isSkipped() { return false; }
        @Override public void setResult(Object r) { setResultCalled = true; result = r; }
        @Override public void setThrowable(Throwable t) { throwable = t; }
    }
}
