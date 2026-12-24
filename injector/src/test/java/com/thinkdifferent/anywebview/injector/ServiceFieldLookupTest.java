package com.thinkdifferent.anywebview.injector;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public class ServiceFieldLookupTest {

    @Test
    public void findsDeclaredPrivateFieldByPreferredName() throws Exception {
        NamedHolder holder = new NamedHolder();
        Field field = WebViewProviderInjector.findFieldByNameOrType(
                holder.getClass(), "mImpl", type -> type == Target.class);
        assertEquals("mImpl", field.getName());
        assertSame(holder.mImpl, field.get(holder));
    }

    @Test
    public void findsPackagePrivateFieldInSuperclass() throws Exception {
        SubHolder holder = new SubHolder();
        Field field = WebViewProviderInjector.findFieldByNameOrType(
                holder.getClass(), "mTarget", type -> type == Target.class);
        assertEquals("mTarget", field.getName());
        assertSame(holder.mTarget, field.get(holder));
    }

    @Test
    public void fallsBackToUniqueMatchingTypeInSuperclass() throws Exception {
        RenamedHolder holder = new RenamedHolder();
        Field field = WebViewProviderInjector.findFieldByNameOrType(
                holder.getClass(), "mImpl", type -> type == Target.class);
        assertEquals("renamedImpl", field.getName());
        assertSame(holder.renamedImpl, field.get(holder));
    }

    @Test
    public void nameMatchTakesPriorityOverTypeMatch() throws Exception {
        NameVsTypeHolder holder = new NameVsTypeHolder();
        Field field = WebViewProviderInjector.findFieldByNameOrType(
                holder.getClass(), "mImpl", type -> type == Target.class);
        assertEquals("mImpl", field.getName());
        assertSame(holder.mImpl, field.get(holder));
    }

    @Test
    public void ambiguousTypeFallbackThrowsNoSuchFieldException() throws Exception {
        AmbiguousHolder holder = new AmbiguousHolder();
        try {
            WebViewProviderInjector.findFieldByNameOrType(
                    holder.getClass(), "mImpl", type -> type == Target.class);
            fail("Expected NoSuchFieldException for two fields matching by type");
        } catch (NoSuchFieldException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("ambiguous"));
        }
    }

    @Test
    public void missingNameAndNoMatchingTypeThrowsNoSuchFieldException() throws Exception {
        try {
            WebViewProviderInjector.findFieldByNameOrType(
                    String.class, "mImpl", type -> type == Target.class);
            fail("Expected NoSuchFieldException when neither name nor type matches");
        } catch (NoSuchFieldException expected) {
            // Expected.
        }
    }

    @Test
    public void appendToServiceMergesThroughRenamedAndInheritedFields() throws Exception {
        List<String> errors = new ArrayList<>();
        WebViewProviderInjector injector = new WebViewProviderInjector("test", silentLogger(errors));
        ProviderInfo stock = new ProviderInfo("stock");
        ProviderInfo extra = new ProviderInfo("extra");
        seedCache(injector, new ProviderInfo[]{extra});

        ProviderInfo[] initial = {stock};
        SystemInterfaceImpl impl = new SystemInterfaceImpl(initial);

        Object service = new SubServiceWithRenamedFields(new UpdaterWithRenamedFields(impl));
        injector.appendToService(service, new FixtureClassLoader(true));

        assertTrue(errors.isEmpty());
        Field mergedField = SystemInterfaceImpl.class.getDeclaredField("renamedProviders");
        mergedField.setAccessible(true);
        Object merged = mergedField.get(impl);
        assertEquals(2, Array.getLength(merged));
        assertSame(stock, Array.get(merged, 0));
        assertSame(extra, Array.get(merged, 1));
    }

    @Test
    public void appendToServiceLeavesFieldUntouchedWhenInterfaceFieldIsAmbiguous() throws Exception {
        List<String> errors = new ArrayList<>();
        WebViewProviderInjector injector = new WebViewProviderInjector("test", silentLogger(errors));
        ProviderInfo stock = new ProviderInfo("stock");
        seedCache(injector, new ProviderInfo[]{new ProviderInfo("extra")});

        ProviderInfo[] initial = {stock};
        SystemInterfaceImpl impl = new SystemInterfaceImpl(initial);

        Object service = new ServiceWithAmbiguousInterface(
                new AmbiguousUpdater(impl, new SystemInterfaceImpl(new ProviderInfo[0])));
        injector.appendToService(service, new FixtureClassLoader(true));

        assertEquals(1, errors.size());
        assertTrue(errors.get(0).contains("failed to append providers at WebView service startup"));
        Field providersField = SystemInterfaceImpl.class.getDeclaredField("renamedProviders");
        providersField.setAccessible(true);
        assertSame(initial, providersField.get(impl));
    }

    @Test
    public void nameLookupWorksWithoutSystemInterfaceClassAvailable() throws Exception {
        List<String> errors = new ArrayList<>();
        WebViewProviderInjector injector = new WebViewProviderInjector("test", silentLogger(errors));
        ProviderInfo stock = new ProviderInfo("stock");
        ProviderInfo extra = new ProviderInfo("extra");
        seedCache(injector, new ProviderInfo[]{extra});

        ProviderInfo[] initial = {stock};
        SystemInterfaceImpl impl = new SystemInterfaceImpl(initial);
        NamedService service = new NamedService(new NamedUpdater(impl));

        injector.appendToService(service, new FixtureClassLoader(false));

        assertTrue(errors.isEmpty());
        assertEquals(2, Array.getLength(impl.renamedProviders));
        assertSame(stock, Array.get(impl.renamedProviders, 0));
        assertSame(extra, Array.get(impl.renamedProviders, 1));
    }

    private static final class NamedUpdater {
        private final FakeSystemInterface mSystemInterface;

        NamedUpdater(FakeSystemInterface systemInterface) {
            this.mSystemInterface = systemInterface;
        }
    }

    private static final class NamedService {
        private final NamedUpdater mImpl;

        NamedService(NamedUpdater updater) {
            this.mImpl = updater;
        }
    }

    private static Logger silentLogger(List<String> errors) {
        return new Logger() {
            @Override public void d(String message) { }
            @Override public void w(String message) { }
            @Override public void e(String message, Throwable t) { errors.add(message); }
        };
    }

    private static void seedCache(WebViewProviderInjector injector, Object extras) throws Exception {
        setField(injector, "classWebViewProviderInfo", ProviderInfo.class);
        setField(injector, "providerPackageNameField",
                ProviderInfo.class.getField("packageName"));
        setField(injector, "stockSignatureOverrides", new HashMap<String, Object>());
        setField(injector, "extraProviders", extras);
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = WebViewProviderInjector.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    public static final class ProviderInfo {
        public final String packageName;

        public ProviderInfo(String packageName) {
            this.packageName = packageName;
        }
    }

    private interface FakeSystemInterface {
    }

    public static final class SystemInterfaceImpl implements FakeSystemInterface {
        private ProviderInfo[] renamedProviders;

        SystemInterfaceImpl(ProviderInfo[] providers) {
            this.renamedProviders = providers;
        }
    }

    private static final class UpdaterWithRenamedFields {
        private final FakeSystemInterface renamedInterface;

        UpdaterWithRenamedFields(FakeSystemInterface systemInterface) {
            this.renamedInterface = systemInterface;
        }
    }

    private static class ServiceBase {
        private final UpdaterWithRenamedFields renamedImpl;

        ServiceBase(UpdaterWithRenamedFields updater) {
            this.renamedImpl = updater;
        }
    }

    private static final class SubServiceWithRenamedFields extends ServiceBase {
        SubServiceWithRenamedFields(UpdaterWithRenamedFields updater) {
            super(updater);
        }
    }

    private static final class AmbiguousUpdater {
        private final FakeSystemInterface firstIf;
        private final FakeSystemInterface secondIf;

        AmbiguousUpdater(FakeSystemInterface first, FakeSystemInterface second) {
            this.firstIf = first;
            this.secondIf = second;
        }
    }

    private static final class ServiceWithAmbiguousInterface {
        private final AmbiguousUpdater renamedImpl;

        ServiceWithAmbiguousInterface(AmbiguousUpdater updater) {
            this.renamedImpl = updater;
        }
    }

    private static final class FixtureClassLoader extends ClassLoader {
        private final boolean provideSystemInterfaceClass;

        FixtureClassLoader(boolean provideSystemInterfaceClass) {
            super(ServiceFieldLookupTest.class.getClassLoader());
            this.provideSystemInterfaceClass = provideSystemInterfaceClass;
        }

        @Override
        public Class<?> loadClass(String name) throws ClassNotFoundException {
            if ("com.android.server.webkit.SystemInterface".equals(name)
                    && provideSystemInterfaceClass) {
                return FakeSystemInterface.class;
            }
            if ("android.webkit.WebViewProviderInfo".equals(name)) {
                return ProviderInfo.class;
            }
            return super.loadClass(name);
        }
    }

    private static final class Target {
    }

    private static final class OtherType {
    }

    private static final class NamedHolder {
        private final Target mImpl = new Target();
        private final OtherType unrelated = new OtherType();
    }

    private static class SuperHolder {
        final Target mTarget = new Target();
    }

    private static final class SubHolder extends SuperHolder {
    }

    private static class RenamedBase {
        final Target renamedImpl = new Target();
    }

    private static final class RenamedHolder extends RenamedBase {
    }

    private static final class NameVsTypeHolder {
        final OtherType mImpl = new OtherType();
        final Target renamedImpl = new Target();
    }

    private static final class AmbiguousHolder {
        final Target first = new Target();
        final Target second = new Target();
    }
}
