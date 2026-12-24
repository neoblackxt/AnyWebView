package com.thinkdifferent.anywebview.injector;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.lang.reflect.Method;

public class ChangeProviderLookupTest {

    public static class PublicChangeImpl {
        public String changeProviderAndSetting(String pkg) {
            return "public:" + pkg;
        }
    }

    /** Mirrors Android 9-11: changeProviderAndSetting is package-private and updateCurrent... absent. */
    public static class PackagePrivateImpl {
        String changeProviderAndSetting(String pkg) {
            return "pkg-private:" + pkg;
        }
    }

    public static class BaseWithPackagePrivate {
        String changeProviderAndSetting(String pkg) {
            return "super:" + pkg;
        }
    }

    public static class SubclassOfPackagePrivate extends BaseWithPackagePrivate {
    }

    /** Fallback path where only updateCurrentWebViewPackage exists. */
    public static class UpdateOnlyImpl {
        String updateCurrentWebViewPackage(String pkg) {
            return "update:" + pkg;
        }
    }

    public static class NoMethodImpl {
    }

    @Test
    public void findsPublicMethodOnAndroid15Plus() throws Exception {
        Method m = WebViewProviderInjector.findChangeProviderMethod(PublicChangeImpl.class);
        assertEquals("changeProviderAndSetting", m.getName());
        assertEquals("public:com.android.webview", m.invoke(new PublicChangeImpl(), "com.android.webview"));
    }

    @Test
    public void findsPackagePrivateMethodWhenGetMethodFailsAsOnAndroid9to11() throws Exception {
        try {
            PackagePrivateImpl.class.getMethod("changeProviderAndSetting", String.class);
            fail("fixture must hide method from getMethod (package-private)");
        } catch (NoSuchMethodException expected) {
            // Confirms the fixture reproduces Android 9-11 visibility.
        }
        Method m = WebViewProviderInjector.findChangeProviderMethod(PackagePrivateImpl.class);
        assertEquals("changeProviderAndSetting", m.getName());
        m.setAccessible(true);
        assertEquals("pkg-private:com.android.webview",
                m.invoke(new PackagePrivateImpl(), "com.android.webview"));
    }

    @Test
    public void findsPackagePrivateMethodDeclaredOnSuperclass() throws Exception {
        Method m = WebViewProviderInjector.findChangeProviderMethod(SubclassOfPackagePrivate.class);
        assertEquals(BaseWithPackagePrivate.class, m.getDeclaringClass());
        m.setAccessible(true);
        assertEquals("super:pkg", m.invoke(new SubclassOfPackagePrivate(), "pkg"));
    }

    @Test
    public void fallsBackToUpdateCurrentWebViewPackageWhenChangeMethodMissing() throws Exception {
        Method m = WebViewProviderInjector.findChangeProviderMethod(UpdateOnlyImpl.class);
        assertEquals("updateCurrentWebViewPackage", m.getName());
        m.setAccessible(true);
        assertEquals("update:pkg", m.invoke(new UpdateOnlyImpl(), "pkg"));
    }

    @Test
    public void throwsNoSuchMethodWhenNothingAvailable() {
        try {
            WebViewProviderInjector.findChangeProviderMethod(NoMethodImpl.class);
            fail("expected NoSuchMethodException");
        } catch (NoSuchMethodException expected) {
            assertTrue(expected.getMessage().contains("changeProviderAndSetting"));
        }
    }
}
