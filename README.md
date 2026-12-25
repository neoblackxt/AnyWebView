# AnyWebView

Any WebView is OK!

<p>
<a href="https://apt.izzysoft.de/packages/com.thinkdifferent.anywebview"><img src="https://gitlab.com/IzzyOnDroid/repo/-/raw/master/assets/IzzyOnDroidButtonGreyBorder_nofont.png" height="28" alt="Get it at IzzyOnDroid"></a>
<a href="https://apt.izzysoft.de/packages/com.thinkdifferent.anywebview"><img src="https://img.shields.io/endpoint?url=https://apt.izzysoft.de/fdroid/api/v1/shield/com.thinkdifferent.anywebview&label=IzzyOnDroid&style=for-the-badge" height="28" alt="IzzyOnDroid version"></a>
<a href="https://shields.rbtlog.dev/com.thinkdifferent.anywebview"><img src="https://shields.rbtlog.dev/simple/com.thinkdifferent.anywebview?style=for-the-badge" height="28" alt="RB status"></a>
</p>

### Feature

It tries to detect all system webviews and add them to the developer options -> WebView implementation list.

<img src=".github/webviews.jpg" width="720"/>

### Compatibility

Android 7.0 is the minimum: the WebView provider-selection mechanism this app hooks was introduced in Nougat, so there is nothing to hook on older releases.

Framework requirement: **v1.5.0 and later** support frameworks implementing libxposed **API 100 (annotation-style)** and **API 101+**, and also include the legacy `de.robv` entry for pre-libxposed frameworks. Older **v1.4 - v1.4.5** release APKs only contain the libxposed API 101 entry point and need a framework implementing libxposed API >= 101 (e.g. Vector-SR, Vector v2.1 and later, LSPosed 2.2.1); they cannot load on API 100 frameworks such as JingMatrix's LSPosed 1.11 (earlier text here and in [#32](https://github.com/neoblackxt/AnyWebView/issues/32) wrongly listed "LSPosed 1.11+" as API >= 101 — see [#41](https://github.com/neoblackxt/AnyWebView/issues/41)).

Starting with v1.5.0, the APK declares two libxposed entry points in `META-INF/xposed/java_init.list` (with `minApiVersion=100` and `targetApiVersion=101`), and only one of them runs on a given framework:

- `AnyWebViewModule` (no-arg constructor, `onSystemServerStarting`, interceptor API) on libxposed **API >= 101** frameworks (e.g. Vector-SR, Vector v2.2, LSPosed 2.2.1).
- `AnyWebViewApi100Module` (`(XposedInterface, ModuleLoadedParam)` constructor, `onSystemServerLoaded`, `@XposedHooker` callbacks) on **annotation-style libxposed API 100** frameworks (official LSPosed v1.9.x, JingMatrix's LSPosed v1.11). Because `targetApiVersion` stays 101 (so Vector-family daemons still pick `java_init.list`), managers on API 100 frameworks may show a red "designed for a newer Xposed version" hint; the module can still be enabled and works.

Real-device tested with this dual-entry code: Vector v2.2 (API 102), JingMatrix LSPosed v1.11.0 (7209, API 100) and official LSPosed v1.9.2 (7024, API 100) on Mi 10 Pro (Android 13), plus Android 12 (LineageOS 19.1) with JingMatrix LSPosed 1.11 and Bromite confirmed by the reporter on the PR #42 CI build ([#41](https://github.com/neoblackxt/AnyWebView/issues/41#issuecomment-8039026667); module code identical to the merged build). Not yet tested: official LSPosed 2.x, Vector-SR, Vector v2.0, and frameworks implementing the unreleased hooker-object variant of API 100. The legacy `de.robv` entry (`assets/xposed_init`) remains included for pre-libxposed frameworks that do not read `java_init.list` (v1.3 also works on them and on API 100 frameworks via that legacy entry).

Latest release compatibility:

| Android | Status | Environment (real-device reports) |
|---|---|---|
| 7 - 9 | not established | the hooked internals have been stable since Android 7; success and failure reports are welcome |
| 10 - 12 | confirmed working | Vector SR + AOSmium/Cromite WebView, see [#32](https://github.com/neoblackxt/AnyWebView/issues/32); LineageOS 19.1 (Android 12) + JingMatrix LSPosed 1.11 + Bromite with the dual-entry build, see [#41](https://github.com/neoblackxt/AnyWebView/issues/41#issuecomment-8039026667) |
| 13 - 14 | confirmed working | Vector SR + AOSmium WebView on an SM-G780G (stock One UI 13, LineageOS 22), see [#32](https://github.com/neoblackxt/AnyWebView/issues/32) |
| 15 | confirmed working | Vector SR + AOSmium WebView on an SM-G780G, see [#32](https://github.com/neoblackxt/AnyWebView/issues/32) |
| 16 | confirmed working | AOSP-style ROMs: LineageOS 16 QPR2 with Vector canary + KowSU, see [#32](https://github.com/neoblackxt/AnyWebView/issues/32); stock Pixel with Cromite, see [#35](https://github.com/neoblackxt/AnyWebView/issues/35). Samsung One UI 8: requires v1.4.5+ (constructor fallback when `getWebViewPackages` is absent), see [#37](https://github.com/neoblackxt/AnyWebView/issues/37) |
| 17 | confirmed working | Vector SR + AOSmium WebView on PixelOS (SM-G780G), see [#32](https://github.com/neoblackxt/AnyWebView/issues/32) |

On Samsung One UI 9 / Android 17 (Galaxy Z Fold 7), `SystemImpl` exposes neither `getWebViewPackages` nor declared constructors to hook, so **the v1.4.5 release APK and earlier do not support it; use v1.5.0 or later**. These builds hook `WebViewUpdateService.onStart` to merge providers at service startup (added in [#39](https://github.com/neoblackxt/AnyWebView/pull/39)); the reporter confirmed the branch build on Fold 7 with Vector 2.2 ([comment](https://github.com/neoblackxt/AnyWebView/pull/39#issuecomment-7499898133)), and an earlier boot log showed AOSmium appended at `onStart` ([log](https://github.com/neoblackxt/AnyWebView/pull/39#issuecomment-7262173758)).

### Usage

Android Framework should be selected in LSPosed.

Open AnyWebView's module settings from Vector/LSPosed to see installed WebView packages
for the current Android user, including disabled providers. The list allows one selection
and saves it without root. If the app has root access, it also tries to switch immediately.
When the settings app connects to libxposed, it syncs the choice to the framework. Both
modern libxposed entry points (API >= 101 and annotation-style API 100) read it at startup
and pass it to Android during WebView initialization. Legacy Xposed reads the app's saved
choice later in startup. If the package is missing, Android continues using its fallback and
AnyWebView checks the saved choice on the next startup.
Reset clears the saved choice and leaves the currently active provider in place.
If root is unavailable, refused, hidden, or does not finish in time, the choice is still saved
and the screen reports that root was not granted rather than distinguishing the cause.
There is no app launcher icon: the settings activity exposes `MAIN` with the Xposed
`MODULE_SETTINGS` category and Android's `CATEGORY_INFO` fallback for framework managers.
Discovery shares the injector's `WebViewLibrary` metadata check;
`QUERY_ALL_PACKAGES` visibility allows it to find providers with arbitrary package names
on Android 11 and later. On ROMs that separately gate app-list access, the screen prompts
you to grant that permission and reopen it.

A webview app must be installed for all users (or in all spaces, so-called Dual app, Second space, etc.) to be selectable. Maybe deleting redundant users is alternative.
adb command:

Enable "[redundant packages](https://chromium.googlesource.com/chromium/src/+/HEAD/android_webview/docs/quick-start.md#valid-package-is-not-installed_enabled-for-all-users)" (Maybe it won't work, but that's OK.):

`adb shell cmd webviewupdate enable-redundant-packages`

Get USER_ID list:

`adb shell pm list users`

Each user entry is as follow: UserInfo{USER_ID:USERNAME:INT} , USER_ID 0 is the main user.

Install apk for specific USER_ID:

`adb install --user USER_ID PATH/TO/APK/ON/COMPUTER`

or

`adb shell pm install-existing --user USER_ID PACKAGE.NAME.OF.APK` (for apks already installed for one user)

or

`adb push PATH/TO/APK/ON/COMPUTER PATH/TO/APK/ON/PHONE` (copy an apk file to phone from computer)

`adb shell pm install --user USER_ID PATH/TO/APK/ON/PHONE`

Delete a user (NOT RECOMENDED, be careful, you may lose important data):

`adb shell pm remove-user USER_ID`

All the `adb shell pm ...` commands above can be run in an Android terminal simulator(root access granted) as `pm ...`

Reboot to take effect.

### FAQ

Can I set Chrome as the system webview implementation?

Only supported on Android 8-9, not supported on Android 10+. It is Google's policy that Google Chrome app is no longer the WebView provider in Android 10. Even though it is listed in the WebView implementation, it does not work on Android 10+. Related discussion: [AnyWebView#12](https://github.com/neoblackxt/AnyWebView/issues/12#issuecomment-1644258502)

Is Bromite/Mulch/Vanadium etc. system webview supported?

Yes.

Does the WebView need to be installed as a system app?

No — a normally installed WebView APK is enough. Stock Android treats being a system app merely as a signature-check bypass, not a requirement, and AnyWebView registers each provider with its own signature so it passes validation either way. This also covers forks that reuse a stock package name, such as Cromite SystemWebView (`com.android.webview`): the stock entry's declared signature is rewritten to the installed APK's, so it is selectable without a Magisk module.

Does this still work on Android 17?

Yes — confirmed working on Android 17 (PixelOS custom ROM, Vector SR + AOSmium WebView, see [#32](https://github.com/neoblackxt/AnyWebView/issues/32)). The internal interfaces behind this are unchanged on the AOSP master branch and have been stable since Android 7. Details: [Discussion #31](https://github.com/neoblackxt/AnyWebView/discussions/31)

### Build

- **JDK:** OpenJDK 17 (Temurin)
- **OS:** Linux recommended (releases are built on `ubuntu-24.04` via GitHub Actions)
- **Command:** `./gradlew assembleRelease` -> APK in `app/build/outputs/apk/release/`
  (`app-release-unsigned.apk` without signing, `app-release.apk` with signing)
- **Signing:** optional, via environment variables `KEYSTORE_FILE`,
  `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` (set by the Release workflow
  from repository secrets; unset = unsigned build)

Toolchain is pinned: Gradle 8.9 (wrapper), AGP 8.7.3, exact dependency versions.

### Learn More (For Developers)

[WebView quick start](https://chromium.googlesource.com/chromium/src/+/HEAD/android_webview/docs/quick-start.md)

[WebView for AOSP system integrators](https://chromium.googlesource.com/chromium/src/+/HEAD/android_webview/docs/aosp-system-integration.md)

[WebView Architecture](https://chromium.googlesource.com/chromium/src/+/HEAD/android_webview/docs/architecture.md)

[Installing SystemWebView](https://github.com/bromite/bromite/wiki/Installing-SystemWebView)

[android_webview/nonembedded](https://chromium.googlesource.com/chromium/src/+/HEAD/android_webview/nonembedded/)

[WebView Providers](https://chromium.googlesource.com/chromium/src/+/HEAD/android_webview/docs/webview-providers.md)

[WebViewFactory.java](https://android.googlesource.com/platform/frameworks/base/+/master/core/java/android/webkit/WebViewFactory.java)

