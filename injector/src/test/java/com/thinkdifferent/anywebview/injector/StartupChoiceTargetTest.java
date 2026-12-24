package com.thinkdifferent.anywebview.injector;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import org.junit.Test;

public class StartupChoiceTargetTest {

    private static final class CountingLogger implements Logger {
        int errors;

        @Override public void d(String message) { }
        @Override public void w(String message) { }
        @Override public void e(String message, Throwable t) { errors++; }
    }

    public static class FakeUpdater {
        public Object findPreferredWebViewPackage() {
            return "original";
        }
    }

    public static class ModernImpl {
        public Object findPreferredWebViewPackage() {
            return "modern";
        }
    }

    public static class OlderImpl {
        public FakeUpdater mWebViewUpdater = new FakeUpdater();
    }

    public static class MissingImpl {
    }

    public static class FakeService {
        public final Object mImpl;

        public FakeService(Object impl) {
            this.mImpl = impl;
        }

        public Object getContext() {
            // useStartupSelection catches any failure here and logs via Logger.e; that lets the
            // test count attempts to apply the choice without needing an Android Context.
            throw new IllegalStateException("unit-test context stop");
        }
    }

    @Test
    public void resolvesMethodOnImplAndFiresOnceForMatchingTarget() throws Exception {
        ModernImpl impl = new ModernImpl();
        CountingLogger logger = new CountingLogger();
        WebViewProviderInjector injector = new WebViewProviderInjector("test", logger);
        FakeService service = new FakeService(impl);

        StartupChoiceTarget target = new StartupChoiceTarget(
                injector, service, getClass().getClassLoader(), "com.example.webview");

        assertEquals("findPreferredWebViewPackage", target.method().getName());
        assertEquals(ModernImpl.class, target.method().getDeclaringClass());

        target.beforeInvoke(new Object()); // different instance: must not apply
        assertEquals(0, logger.errors);

        target.beforeInvoke(impl); // matching instance: applies once
        assertEquals(1, logger.errors);

        target.beforeInvoke(impl); // subsequent calls on same target: ignored
        target.beforeInvoke(impl);
        assertEquals(1, logger.errors);
    }

    @Test
    public void fallsBackToMWebViewUpdaterFieldWhenImplHasNoMethod() throws Exception {
        OlderImpl impl = new OlderImpl();
        CountingLogger logger = new CountingLogger();
        WebViewProviderInjector injector = new WebViewProviderInjector("test", logger);
        FakeService service = new FakeService(impl);

        StartupChoiceTarget target = new StartupChoiceTarget(
                injector, service, getClass().getClassLoader(), "com.example.webview");

        assertEquals(FakeUpdater.class, target.method().getDeclaringClass());
        target.beforeInvoke(impl.mWebViewUpdater);
        assertEquals(1, logger.errors);
        target.beforeInvoke(impl.mWebViewUpdater);
        assertEquals(1, logger.errors);
    }

    @Test
    public void failsAtConstructionWhenPreferredMethodAbsentEverywhere() {
        CountingLogger logger = new CountingLogger();
        WebViewProviderInjector injector = new WebViewProviderInjector("test", logger);
        try {
            new StartupChoiceTarget(injector, new FakeService(new MissingImpl()),
                    getClass().getClassLoader(), "com.example.webview");
            fail("expected ReflectiveOperationException when neither method nor fallback exists");
        } catch (ReflectiveOperationException expected) {
            // Missing fields/method surface as ReflectiveOperationException for the adapter to log.
        }
        assertEquals(0, logger.errors);
    }
}
