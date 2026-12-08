package com.thinkdifferent.anywebview.injector;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.util.Base64;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Framework-agnostic core of the module: given the WebViewProviderInfo[] returned by
 * SystemImpl.getWebViewPackages(), or read from its backing field when the getter is absent,
 * produce a longer array with every installed WebView provider appended, and with stock entries
 * whose package is installed under a different signature rewritten to carry the installed one.
 *
 * This class deliberately has no Xposed dependency of any kind, so the same logic backs both the
 * de.robv (assets/xposed_init) and libxposed (META-INF/xposed/java_init.list) entry points. Each
 * entry point owns exactly one instance, and therefore one cache.
 */
public final class WebViewProviderInjector {

    /** Which entry point owns this instance, for log attribution. */
    private final String via;
    /** Framework-appropriate log sink, supplied by the entry point. */
    private final Logger logger;

    private Class<?> classWebViewProviderInfo;
    private Field providerPackageNameField;
    private Object extraProviders;
    private final Map<Object, Object> originalProviderFields = new WeakHashMap<>();
    private boolean watchingProvider;
    private final ExecutorService selectionWorker = Executors.newSingleThreadExecutor(
            task -> new Thread(task, "AnyWebViewSelection"));
    /**
     * Replacements for stock entries whose installed package is signed differently than the ROM
     * config declares, keyed by package name. Filled by the same pass that computes
     * extraProviders, so it shares that result's cache.
     */
    private Map<String, Object> stockSignatureOverrides;

    public WebViewProviderInjector(String via, Logger logger) {
        this.via = via;
        this.logger = logger;
    }

    /**
     * Returns a WebViewProviderInfo[] consisting of stockProviders plus every installed provider
     * not already present, with stock entries whose package is installed under a different
     * signature replaced by entries carrying the installed signature, or null when there is
     * nothing to add or change or anything went wrong. Callers substitute the returned array for
     * the hooked method's result; returning null means "leave the original result alone".
     *
     * @param systemImpl  the SystemImpl instance the hooked call was made on
     * @param classLoader the system_server class loader
     */
    public synchronized Object appendTo(Object systemImpl, Object stockProviders, ClassLoader classLoader) {
        try {
            if (stockProviders == null) {
                return null;
            }
            int stockLen = Array.getLength(stockProviders);

            // getWebViewPackages() is called repeatedly (provider selection, package-change
            // handling, shell commands). Enumerating every installed package on each call would
            // run a full PackageManager sweep in system_server, so the result is cached.
            if (extraProviders == null) {
                Context context = findSystemContext(systemImpl, classLoader);
                if (context == null) {
                    logger.w(via + ": no system Context, leaving provider list untouched");
                    return null;
                }
                PackageManager pm = context.getPackageManager();
                if (pm == null) {
                    logger.w(via + ": no PackageManager, leaving provider list untouched");
                    return null;
                }
                classWebViewProviderInfo = classLoader.loadClass("android.webkit.WebViewProviderInfo");
                providerPackageNameField = classWebViewProviderInfo.getField("packageName");
                Constructor<?> constructor = classWebViewProviderInfo.getConstructor(
                        /*packageName*/ String.class, /*description*/ String.class,
                        /*availableByDefault*/ boolean.class, /*isFallback*/ boolean.class,
                        /*signatures*/ String[].class);
                stockSignatureOverrides = new HashMap<>();
                extraProviders = buildExtraProviders(stockProviders, stockLen, pm, constructor);
            }

            // Constructor chaining can invoke the field hook again with its own merged output.
            // Filter cached extras against the input so repeated injection is a no-op.
            List<Object> mergedProviders = new ArrayList<>(
                    stockLen + Array.getLength(extraProviders));
            Set<String> packageNames = new HashSet<>();
            int overrideCount = 0;
            for (int i = 0; i < stockLen; i++) {
                Object stock = Array.get(stockProviders, i);
                String packageName = (String) providerPackageNameField.get(stock);
                packageNames.add(packageName);
                Object override = stockSignatureOverrides.get(packageName);
                if (override != null && override != stock) {
                    overrideCount++;
                }
                mergedProviders.add(override != null ? override : stock);
            }
            for (int i = 0; i < Array.getLength(extraProviders); i++) {
                Object extra = Array.get(extraProviders, i);
                String packageName = (String) providerPackageNameField.get(extra);
                if (packageNames.add(packageName)) {
                    mergedProviders.add(extra);
                }
            }

            int extraLen = mergedProviders.size() - stockLen;
            if (extraLen == 0 && overrideCount == 0) {
                return null;
            }
            Object merged = Array.newInstance(classWebViewProviderInfo, mergedProviders.size());
            for (int i = 0; i < mergedProviders.size(); i++) {
                Array.set(merged, i, mergedProviders.get(i));
            }
            logger.d(via + ": appended " + extraLen + " provider(s) to " + stockLen
                    + " stock entries, rewrote signatures on " + overrideCount);
            return merged;
        } catch (Throwable t) {
            logger.e(via + ": failed to append WebView providers", t);
            return null;
        }
    }

    /**
     * Resolves the SystemImpl field holding the provider array when getWebViewPackages() is
     * absent and callers read the field directly: the AOSP name first, then the only
     * WebViewProviderInfo[]-typed field in case the build renamed it. Returns an accessible
     * field, or null when no field exists or the type-based lookup is ambiguous.
     */
    public Field findProviderPackagesField(Class<?> classSystemImpl, ClassLoader classLoader) {
        try {
            Field field = classSystemImpl.getDeclaredField("mWebViewProviderPackages");
            field.setAccessible(true);
            return field;
        } catch (NoSuchFieldException missingAospField) {
            // fall through to the type-based lookup below
        } catch (Throwable t) {
            logger.e(via + ": failed to read SystemImpl fields", t);
            return null;
        }
        try {
            Class<?> providerArrayType = Array.newInstance(
                    classLoader.loadClass("android.webkit.WebViewProviderInfo"), 0).getClass();
            Field providerField = null;
            for (Field candidate : classSystemImpl.getDeclaredFields()) {
                if (candidate.getType() != providerArrayType) {
                    continue;
                }
                if (providerField != null) {
                    logger.w(via + ": multiple WebViewProviderInfo[] fields,"
                            + " cannot choose the provider field by type");
                    return null;
                }
                providerField = candidate;
            }
            if (providerField != null) {
                providerField.setAccessible(true);
                return providerField;
            }
        } catch (Throwable t) {
            logger.e(via + ": failed to locate the provider field by type", t);
        }
        return null;
    }

    /**
     * Constructor-hook counterpart of appendTo() for builds without getWebViewPackages():
     * merges the stock array currently in the field and writes the result back, so subsequent
     * direct readers of the field observe the appended providers.
     */
    public synchronized void appendToField(Object systemImpl, Field providerPackagesField,
                              ClassLoader classLoader) {
        try {
            Object stock = providerPackagesField.get(systemImpl);
            Object merged = appendTo(systemImpl, stock, classLoader);
            if (merged != null) {
                originalProviderFields.putIfAbsent(systemImpl, stock);
                providerPackagesField.set(systemImpl, merged);
            }
        } catch (Throwable t) {
            logger.e(via + ": failed to append WebView providers", t);
        }
    }

    /** Handles ROMs that initialize SystemImpl's fields outside its own constructor. */
    public void appendToService(Object service, ClassLoader classLoader) {
        try {
            Object systemImpl = getField(getField(service, "mImpl"), "mSystemInterface");
            Field providers = findProviderPackagesField(systemImpl.getClass(), classLoader);
            if (providers != null) {
                appendToField(systemImpl, providers, classLoader);
            }
        } catch (Throwable t) {
            logger.e(via + ": failed to append providers at WebView service startup", t);
        }
    }

    /** Register at service startup, including ROMs that inline WebView preparation. */
    void watchSelection(Object service, ClassLoader classLoader, boolean usesProviderField) {
        try {
            Context context = (Context) service.getClass().getMethod("getContext").invoke(service);
            synchronized (this) {
                if (!watchingProvider) {
                    IntentFilter filter = new IntentFilter();
                    filter.addAction(Intent.ACTION_PACKAGE_ADDED);
                    filter.addAction(Intent.ACTION_PACKAGE_REPLACED);
                    filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
                    filter.addDataScheme("package");
                    BroadcastReceiver receiver = new BroadcastReceiver() {
                        @Override
                        public void onReceive(Context context, Intent intent) {
                            String changed = intent.getData() == null ? null
                                    : intent.getData().getSchemeSpecificPart();
                            selectionWorker.execute(() -> reapplySelection(context, service,
                                    classLoader, usesProviderField, changed));
                        }
                    };
                    registerReceiver(context, receiver, filter);
                    // The boot broadcasts arrive after WebView preparation and app startup.
                    IntentFilter boot = new IntentFilter(Intent.ACTION_LOCKED_BOOT_COMPLETED);
                    boot.addAction(Intent.ACTION_BOOT_COMPLETED);
                    registerReceiver(context, receiver, boot);
                    watchingProvider = true;
                }
            }
        } catch (Throwable t) {
            logger.e(via + ": could not start WebView selection restoration", t);
        }
    }

    void onWebViewPrepared(Object service, ClassLoader classLoader, boolean usesProviderField) {
        watchSelection(service, classLoader, usesProviderField);
        Context context = findSystemContext(null, classLoader);
        if (context != null) {
            selectionWorker.execute(() -> reapplySelection(context, service, classLoader,
                    usesProviderField, null));
        }
    }

    private static void registerReceiver(Context context, BroadcastReceiver receiver,
                                         IntentFilter filter) {
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            context.registerReceiver(receiver, filter);
        }
    }

    private void reapplySelection(Context context, Object service, ClassLoader classLoader,
                                  boolean usesProviderField, String changedPackage) {
        try {
            PackageManager pm = context.getPackageManager();
            // Avoid waking the app to read its preference for unrelated package broadcasts.
            if (changedPackage != null && !isEnabledProvider(pm, changedPackage)) {
                return;
            }
            String selected = WebViewSelection.readFromApp(context);
            if (selected == null || (changedPackage != null && !selected.equals(changedPackage))) {
                return;
            }
            if (changedPackage == null && !isEnabledProvider(pm, selected)) {
                return;
            }
            Object impl = getField(service, "mImpl");
            refreshProviders(impl, classLoader, usesProviderField);
            Object valid = getValidPackages(impl, classLoader);
            for (int i = 0; i < Array.getLength(valid); i++) {
                Object provider = Array.get(valid, i);
                if (!selected.equals(provider.getClass().getField("packageName").get(provider))) {
                    continue;
                }
                // Recheck the preference in case the user cleared it during the scan.
                if (selected.equals(WebViewSelection.readFromApp(context))) {
                    if (selected.equals(changeProvider(impl, selected))) {
                        logger.d(via + ": restored preferred WebView " + selected);
                    } else {
                        logger.w(via + ": Android could not switch to " + selected);
                    }
                }
                return;
            }
        } catch (PackageManager.NameNotFoundException missing) {
            // Temporary root can remove the package during reboot. Retry when it returns.
        } catch (Throwable t) {
            logger.e(via + ": could not restore WebView selection", t);
        }
    }

    @SuppressLint("PrivateApi")
    private static Object getValidPackages(Object impl, ClassLoader classLoader)
            throws ReflectiveOperationException {
        Object target = impl;
        Method method;
        try {
            method = impl.getClass().getMethod("getValidWebViewPackages");
        } catch (NoSuchMethodException inlined) {
            // Samsung folds this into the published Binder's read-only method.
            Class<?> manager = classLoader.loadClass("android.os.ServiceManager");
            target = manager.getMethod("getService", String.class).invoke(null, "webviewupdate");
            if (target == null) {
                throw new IllegalStateException("WebView update service is not published");
            }
            method = target.getClass().getMethod("getValidWebViewPackages");
        }
        method.setAccessible(true);
        return method.invoke(target);
    }

    private static String changeProvider(Object impl, String selected)
            throws ReflectiveOperationException {
        Method method;
        try {
            method = impl.getClass().getMethod("changeProviderAndSetting", String.class);
        } catch (NoSuchMethodException inlined) {
            // This is the same update method Samsung calls from its Binder entry point.
            method = impl.getClass().getDeclaredMethod("updateCurrentWebViewPackage", String.class);
        }
        method.setAccessible(true);
        Object result = method.invoke(impl, selected);
        return result instanceof PackageInfo ? ((PackageInfo) result).packageName : (String) result;
    }

    private static boolean isEnabledProvider(PackageManager pm, String packageName)
            throws PackageManager.NameNotFoundException {
        ApplicationInfo info = pm.getApplicationInfo(packageName, PackageManager.GET_META_DATA);
        return info.enabled && WebViewPackages.isProvider(info);
    }

    private synchronized void refreshProviders(Object impl, ClassLoader classLoader,
                                               boolean usesProviderField) throws Exception {
        extraProviders = null;
        if (usesProviderField) {
            Object systemImpl = getField(impl, "mSystemInterface");
            Field field = findProviderPackagesField(systemImpl.getClass(), classLoader);
            if (field != null) {
                // Rebuild from the ROM's entries so an earlier injection cannot become stock.
                Object stock = originalProviderFields.get(systemImpl);
                if (stock == null) {
                    stock = field.get(systemImpl);
                }
                Object merged = appendTo(systemImpl, stock, classLoader);
                if (merged != null) {
                    originalProviderFields.putIfAbsent(systemImpl, stock);
                }
                field.set(systemImpl, merged != null ? merged : stock);
            }
        }
    }

    private static Object getField(Object receiver, String name) throws ReflectiveOperationException {
        Field field = receiver.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(receiver);
    }

    /**
     * Resolves a system_server Context, which yields a PackageManager privileged enough to
     * enumerate every installed package with signatures.
     *
     * On Android 15+ WebViewUpdateService constructs SystemImpl per service and it holds the
     * Context in mContext, so the receiver is the most direct source and is exactly the
     * PackageManager SystemImpl itself uses in getPackageInfoForProvider(). On API 24-34
     * SystemImpl is a LazyHolder singleton with a no-arg constructor and no Context field at all
     * (its SystemInterface methods take a Context parameter instead), so fall back to
     * system_server's own ActivityThread, which is present on every release.
     */
    private Context findSystemContext(Object systemImpl, ClassLoader classLoader) {
        if (systemImpl != null) {
            try {
                Field field = systemImpl.getClass().getDeclaredField("mContext");
                field.setAccessible(true);
                Context context = (Context) field.get(systemImpl);
                if (context != null) {
                    return context;
                }
            } catch (NoSuchFieldException expectedOnOlderReleases) {
                // Pre-Android-15 SystemImpl has no Context field; handled by the fallback below.
            } catch (Throwable t) {
                logger.e(via + ": could not read SystemImpl.mContext", t);
            }
        }
        try {
            Class<?> classActivityThread = Class.forName(
                    "android.app.ActivityThread", false, classLoader);
            Object activityThread = classActivityThread.getMethod("currentActivityThread")
                    .invoke(null);
            if (activityThread != null) {
                return (Context) classActivityThread.getMethod("getSystemContext")
                        .invoke(activityThread);
            }
        } catch (Throwable t) {
            logger.e(via + ": could not reach ActivityThread system context", t);
        }
        return null;
    }

    /**
     * Builds the WebViewProviderInfo[] to append: every installed package declaring
     * com.android.webview.WebViewLibrary meta-data that is not already in the stock list.
     *
     * Packages without that meta-data are skipped because validityResult() rejects them with
     * VALIDITY_NO_LIBRARY_FLAG regardless, so including them would only cost a PackageManager
     * lookup each. Entries are marked availableByDefault so provider selection considers them,
     * and carry their own signature so providerHasValidSignature() passes without relying on a
     * debuggable build. Actual suitability is still decided downstream by validityResult().
     *
     * A package that reuses a stock package name is the one case appending cannot cover: the
     * stock entry stays in the array with the signature the ROM config declares, and Cromite and
     * other forks ship SystemWebView builds as a plain com.android.webview data app, so
     * providerHasValidSignature() rejects the mismatched package and it never becomes
     * selectable. Such entries are therefore recorded in stockSignatureOverrides, rewritten to
     * carry the installed signature, whenever the installed package is signed differently than
     * the stock entry declares. When the signature matches, the stock entry already validates
     * the package natively and the package is skipped as before.
     */
    private Object buildExtraProviders(Object stockProviders, int stockLen, PackageManager pm,
                                       Constructor<?> constructorWebViewProviderInfo)
            throws Exception {
        Map<String, Object> stockEntries = new LinkedHashMap<>();
        for (int i = 0; i < stockLen; i++) {
            Object stockEntry = Array.get(stockProviders, i);
            stockEntries.put((String) providerPackageNameField.get(stockEntry), stockEntry);
        }
        logger.d(via + ": stock providers:" + stockEntries.keySet());

        List<PackageInfo> installedPackageInfoList = pm.getInstalledPackages(
                PackageManager.MATCH_ALL | PackageManager.GET_META_DATA
                        | PackageManager.GET_SIGNATURES);
        if (installedPackageInfoList == null) {
            logger.w(via + ": installedPackageInfoList is null");
            return Array.newInstance(classWebViewProviderInfo, 0);
        }
        logger.d(via + ": installedPackageInfoList length:" + installedPackageInfoList.size());

        List<Object> extras = new ArrayList<>();
        for (PackageInfo packageInfo : installedPackageInfoList) {
            if (!WebViewPackages.isProvider(packageInfo.applicationInfo)) {
                continue;
            }
            Object stockEntry = stockEntries.get(packageInfo.packageName);
            if (stockEntry != null) {
                if (packageInfo.signatures != null && packageInfo.signatures.length > 0
                        && !declaresInstalledSignature(stockEntry, packageInfo)) {
                    stockSignatureOverrides.put(packageInfo.packageName,
                            copyWithInstalledSignature(stockEntry, packageInfo,
                                    constructorWebViewProviderInfo));
                    logger.d(via + ": rewriting stock provider with installed signature:"
                            + packageInfo.packageName);
                } else {
                    logger.d(via + ": skipping already-declared provider:" + packageInfo.packageName);
                }
                continue;
            }
            if (packageInfo.signatures == null || packageInfo.signatures.length == 0) {
                logger.d(via + ": skipping unsigned provider:" + packageInfo.packageName);
                continue;
            }

            String label = pm.getApplicationLabel(packageInfo.applicationInfo).toString();
            String[] signatures = encodeSignatures(packageInfo);
            logger.d(via + ": adding provider:" + packageInfo.packageName + " label:" + label
                    + " signatures:" + signatures.length);
            extras.add(constructorWebViewProviderInfo.newInstance(
                    packageInfo.packageName, label,
                    /*availableByDefault*/ true, /*isFallback*/ false, signatures));
        }

        Object result = Array.newInstance(classWebViewProviderInfo, extras.size());
        for (int i = 0; i < extras.size(); i++) {
            Array.set(result, i, extras.get(i));
        }
        return result;
    }

    /**
     * Mirrors WebViewUpdater.providerHasValidSignature(): true when any signature declared on the
     * stock entry equals one of the installed APK's signatures.
     *
     * WebViewProviderInfo.signatures is Signature[] on Android 9+, but on Android 8.1 and
     * older it holds the raw base64 config strings, so entries are examined one at a time
     * instead of casting the array to a single type.
     */
    private boolean declaresInstalledSignature(Object stockEntry, PackageInfo packageInfo)
            throws Exception {
        Object declared = classWebViewProviderInfo.getField("signatures").get(stockEntry);
        if (declared == null) {
            return false;
        }
        int declaredLen = Array.getLength(declared);
        for (int i = 0; i < declaredLen; i++) {
            Signature signature = parseDeclaredSignature(Array.get(declared, i));
            if (signature == null) {
                continue;
            }
            for (Signature installed : packageInfo.signatures) {
                if (signature.equals(installed)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Converts one declared-signature entry to a Signature: already a Signature on Android 9+,
     * a base64 DER string on earlier releases. Returns null for anything unparseable.
     */
    private static Signature parseDeclaredSignature(Object entry) {
        if (entry instanceof Signature) {
            return (Signature) entry;
        }
        if (entry instanceof String) {
            try {
                return new Signature(Base64.decode((String) entry, Base64.DEFAULT));
            } catch (IllegalArgumentException malformedBase64) {
                return null;
            }
        }
        return null;
    }

    /**
     * Copies a stock entry with the installed APK's signatures; packageName, description,
     * availableByDefault and isFallback are carried over as the ROM declared them.
     */
    private Object copyWithInstalledSignature(Object stockEntry, PackageInfo packageInfo,
                                              Constructor<?> constructorWebViewProviderInfo)
            throws Exception {
        return constructorWebViewProviderInfo.newInstance(
                packageInfo.packageName,
                classWebViewProviderInfo.getField("description").get(stockEntry),
                classWebViewProviderInfo.getField("availableByDefault").get(stockEntry),
                classWebViewProviderInfo.getField("isFallback").get(stockEntry),
                encodeSignatures(packageInfo));
    }

    /**
     * WebViewProviderInfo takes base64-encoded DER certificates, matching the format the
     * framework parses out of config_webview_packages.xml.
     */
    private static String[] encodeSignatures(PackageInfo packageInfo) throws Exception {
        int signsLen = packageInfo.signatures.length;
        String[] signatures = new String[signsLen];
        CertificateFactory certFactory = CertificateFactory.getInstance("X509");
        for (int i = 0; i < signsLen; i++) {
            InputStream certStream = new ByteArrayInputStream(packageInfo.signatures[i].toByteArray());
            X509Certificate x509Cert = (X509Certificate) certFactory.generateCertificate(certStream);
            signatures[i] = Base64.encodeToString(x509Cert.getEncoded(), Base64.NO_WRAP);
        }
        return signatures;
    }
}
