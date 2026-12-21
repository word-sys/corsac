<!-- SPDX-License-Identifier: MPL-2.0 -->
# API 26 -> API 23 Audit Inventory

- **ESR Tag:** `FIREFOX_153_9_0esr_RELEASE`
- **ESR Commit:** `ddb95fa1bb32e33d7ed8c6b615d83b0fb18eadd1`
- **Target ABI:** `armeabi-v7a`
- **Tracked Bugzilla References:** `1982312`, `1978592`

## 1. Git History Mentions (Bugzilla 1982312 / 1978592)

```text
(none in shallow checkout; inspect source tree hits below)
```

## 2. Build & Manifest SDK Floor

```text
build/moz.configure/android-sdk.configure:160:        min_sdk_version="26",
build/moz.configure/android-sdk.configure:166:    default=android_sdk_version.min_sdk_version,
build/moz.configure/android-sdk.configure:173:def valid_android_min_sdk(min_sdk_version, target_sdk_version):
build/moz.configure/android-sdk.configure:174:    if not min_sdk_version:
build/moz.configure/android-sdk.configure:177:        if int(min_sdk_version[0]) > int(target_sdk_version):
build/moz.configure/android-sdk.configure:185:    return min_sdk_version[0]
build/moz.configure/android-sdk.configure:188:set_config("MOZ_ANDROID_MIN_SDK_VERSION", valid_android_min_sdk)
build/moz.configure/android-ndk.configure:35:def min_android_version():
build/moz.configure/android-ndk.configure:36:    # Sync with android_sdk_version.min_sdk_version
build/moz.configure/android-ndk.configure:44:    default=min_android_version,
build/moz.configure/android-ndk.configure:48:@depends("--with-android-version", min_android_version)
mobile/android/geckoview/build.gradle:26:        minSdk project.ext.minSdkVersion
mobile/android/geckoview/build.gradle:58:        buildConfigField 'int', 'MIN_SDK_VERSION', mozconfig.substs.MOZ_ANDROID_MIN_SDK_VERSION;
mobile/android/geckoview_example/build.gradle:15:        minSdk project.ext.minSdkVersion
```

## 3. Java/Kotlin API 26+ Surface (GeckoView & Example)

### 3.1 NotificationChannel

```text
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/ExampleCrashHandler.java:8:import android.app.NotificationChannel;
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/ExampleCrashHandler.java:60:      String id = createNotificationChannel();
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/ExampleCrashHandler.java:130:  private String createNotificationChannel() {
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/ExampleCrashHandler.java:131:    NotificationChannel channel =
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/ExampleCrashHandler.java:132:        new NotificationChannel(
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/ExampleCrashHandler.java:135:    notificationManager.createNotificationChannel(channel);
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/GeckoViewActivity.java:12:import android.app.NotificationChannel;
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/GeckoViewActivity.java:906:    createNotificationChannel();
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/GeckoViewActivity.java:1200:  private void createNotificationChannel() {
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/GeckoViewActivity.java:1204:    NotificationChannel channel = new NotificationChannel(CHANNEL_ID, name, importance);
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/GeckoViewActivity.java:1209:    notificationManager.createNotificationChannel(channel);
```

### 3.2 Autofill Framework

```text
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/doc-files/CHANGELOG.md:780:- Removed deprecated Autofill.Delegate `onAutofill`, Autofill.Node `fillViewStructure`, `getFocused`, `getId`, `getValue`, `getVisible`, Autofill.NodeData `Autofill.Notify`, Autofill.Session `surfaceChanged`.
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/doc-files/CHANGELOG.md:1632:  an autofill virtual structure without using `ViewStructure`. It relies on a new class,
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/doc-files/CHANGELOG.md:1638:  an efficient way to pre-allocate memory when filling `ViewStructure`.
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:43:import android.view.ViewStructure;
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:45:import android.view.autofill.AutofillManager;
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:46:import android.view.autofill.AutofillValue;
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:997:  public void onProvideAutofillVirtualStructure(final ViewStructure structure, final int flags) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1006:    autofillSession.fillViewStructure(this, structure, flags);
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1010:  public void autofill(@NonNull final SparseArray<AutofillValue> values) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1020:      final AutofillValue value = values.valueAt(i);
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1078:    AutofillManager mAutofillManager;
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1081:    private void ensureAutofillManager() {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1082:      if (mDisabled || mAutofillManager != null) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1087:      mAutofillManager = GeckoView.this.getContext().getSystemService(AutofillManager.class);
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1088:      if (mAutofillManager == null) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1119:      ensureAutofillManager();
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1120:      if (mAutofillManager == null) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1124:        mAutofillManager.notifyViewExited(GeckoView.this, data.getId());
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1126:        Log.e(LOGTAG, "Failed to call AutofillManager.notifyViewExited: ", e);
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1145:      ensureAutofillManager();
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1146:      if (mAutofillManager == null) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1150:        mAutofillManager.notifyViewExited(GeckoView.this, focusedData.getId());
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1151:        mAutofillManager.notifyViewEntered(
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1156:            "Failed to call AutofillManager.notifyViewExited or AutofillManager.notifyViewEntered: ",
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1166:      ensureAutofillManager();
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1167:      if (mAutofillManager == null) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1171:        mAutofillManager.notifyViewEntered(
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1174:        Log.e(LOGTAG, "Failed to call AutofillManager.notifyViewEntered: ", e);
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1189:      ensureAutofillManager();
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1190:      if (mAutofillManager == null) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1194:        mAutofillManager.notifyValueChanged(
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1195:            GeckoView.this, data.getId(), AutofillValue.forText(data.getValue()));
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1197:        Log.e(LOGTAG, "Failed to call AutofillManager.notifyValueChanged: ", e);
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1203:      ensureAutofillManager();
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1204:      if (mAutofillManager == null) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1209:        mAutofillManager.cancel();
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1211:        Log.e(LOGTAG, "Failed to call AutofillManager.cancel: ", e);
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1220:      ensureAutofillManager();
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1221:      if (mAutofillManager == null) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1225:        mAutofillManager.commit();
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1227:        Log.e(LOGTAG, "Failed to call AutofillManager.commit: ", e);
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1233:      ensureAutofillManager();
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1234:      if (mAutofillManager == null) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1239:        mAutofillManager.cancel();
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:1241:        Log.e(LOGTAG, "Failed to call AutofillManager.cancel: ", e);
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoSession.java:34:import android.view.ViewStructure;
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoSession.java:8400:   * View#onProvideAutofillVirtualStructure(ViewStructure, int)} , but does not rely on {@link
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoSession.java:8401:   * ViewStructure} to build the tree. This is useful for apps that want to provide autofill
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/Autofill.java:12:import android.view.ViewStructure;
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/Autofill.java:13:import android.view.autofill.AutofillValue;
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/Autofill.java:466:    public void fillViewStructure(
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/Autofill.java:467:        @NonNull final View view, @NonNull final ViewStructure structure, final int flags) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/Autofill.java:469:      fillViewStructure(getRoot(), view, structure, flags);
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/Autofill.java:481:    public void fillViewStructure(
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/Autofill.java:484:        @NonNull final ViewStructure structure,
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/Autofill.java:489:        Log.d(LOGTAG, "fillViewStructure");
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/Autofill.java:497:      structure.setAutofillId(view.getAutofillId(), data.id);
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/Autofill.java:499:      structure.setAutofillValue(AutofillValue.forText(data.value));
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/Autofill.java:505:      final ViewStructure.HtmlInfo.Builder htmlBuilder =
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/Autofill.java:517:        final ViewStructure childStructure = structure.newChild(childCount);
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/Autofill.java:518:        fillViewStructure(child, view, childStructure, flags);
```

### 3.3 Foreground Services & AudioFocusRequest

```text
mobile/android/geckoview/src/main/java/org/mozilla/gecko/GeckoJavaSampler.java:805:      ContextCompat.startForegroundService(GeckoAppShell.getApplicationContext(), serviceIntent);
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/CrashHandler.java:396:        context.startForegroundService(intent);
```

### 3.4 java.nio.file, Fonts, Adaptive Icons, PiP & ColorSpace

```text
mobile/android/geckoview/src/main/java/org/mozilla/gecko/GeckoAppShell.java:934:    return display != null && display.isHdr();
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/GeckoViewActivity.java:15:import android.app.PictureInPictureParams;
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/GeckoViewActivity.java:516:      enterPictureInPictureMode(new PictureInPictureParams.Builder().build());
```

### 3.5 SDK_INT / VERSION_CODES Guards (N / O)

```text
Total matches: 51
mobile/android/geckoview/src/main/java/org/mozilla/gecko/mozglue/GeckoLoader.java:145:                + Build.VERSION.SDK_INT);
mobile/android/geckoview/src/main/java/org/mozilla/gecko/util/IntentUtils.java:211:      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/util/IntentUtils.java:254:      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/util/HardwareCodecCapabilityUtils.java:185:    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/util/HardwareCodecCapabilityUtils.java:396:    return Build.VERSION.SDK_INT >= 29
mobile/android/geckoview/src/main/java/org/mozilla/gecko/util/HardwareCodecCapabilityUtils.java:406:    if (Build.VERSION.SDK_INT < 29) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/util/HardwareCodecCapabilityUtils.java:415:    if (Build.VERSION.SDK_INT < 29) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/HapticFeedbackController.java:69:        if (Build.VERSION.SDK_INT < 27) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/GeckoAppShell.java:924:    if (Build.VERSION.SDK_INT < 30) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/GeckoAppShell.java:941:    if (Build.VERSION.SDK_INT < 34) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/GeckoAppShell.java:1634:    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/GeckoAppShell.java:1646:    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/Clipboard.java:202:    if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/Clipboard.java:243:    if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/SurfaceViewWrapper.java:96:    if (mSurfaceView != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/process/ServiceAllocator.java:36:    return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q;
mobile/android/geckoview/src/main/java/org/mozilla/gecko/process/GeckoProcessType.java:55:    if (pm.isAppZygoteEnabled() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/process/GeckoServiceChildProcess.java:59:    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/GeckoSystemStateListener.java:84:    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/GeckoSystemStateListener.java:147:    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/GeckoSystemStateListener.java:208:    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/media/Sample.java:266:    if (Build.VERSION.SDK_INT >= 31) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/WebAuthnCredentialManager.java:130:    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/WebAuthnCredentialManager.java:232:    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
mobile/android/geckoview/src/main/java/org/mozilla/gecko/WebAuthnCredentialManager.java:326:    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/CrashReporter.java:350:          Build.VERSION.SDK_INT + " (" + Build.VERSION.CODENAME + ")");
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoEditable.java:1087:        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoEditable.java:2106:    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/OverscrollEdgeEffect.java:49:    if (Build.VERSION.SDK_INT < 29) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/OverscrollEdgeEffect.java:50:      // setBlendMode is only supported on SDK_INT >= 29 and above.
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:196:        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:203:        } else if (Build.VERSION.SDK_INT >= 28) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoDisplay.java:538:    if (Build.VERSION.SDK_INT >= 30) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoDisplay.java:552:    if (Build.VERSION.SDK_INT >= 29) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoRuntimeSettings.java:718:      if (enabled && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoSession.java:1126:            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoSession.java:1381:    return Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoSession.java:1963:      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoSession.java:7086:    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoSession.java:7095:    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/CrashHandler.java:436:      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
mobile/android/geckoview/src/main/java/org/mozilla/geckoview/WebAuthnTokenManager.java:626:    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/utils/WindowUtils.java:30:    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/utils/WindowUtils.java:67:    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/utils/WindowUtils.java:108:    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/utils/WindowUtils.java:132:    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/utils/EdgeToEdgeUtils.java:25:    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM || !sEdgeToEdgeEnabled) {
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/utils/EdgeToEdgeUtils.java:46:        || Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/GeckoViewActivity.java:1973:    if (Build.VERSION.SDK_INT > Build.VERSION_CODES.Q) { // latest
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/GeckoViewActivity.java:2275:      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/SettingsActivity.java:48:      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
```

## 4. Native C++/JNI API 24-26 Surface

```text
widget/android/nsWindow.cpp:96:#include "mozilla/java/SurfaceControlManagerWrappers.h"
widget/android/nsWindow.cpp:1082:  java::sdk::SurfaceControl::GlobalRef mSurfaceControl;
widget/android/nsWindow.cpp:1229:      // If we are using SurfaceControl but mSurface is null, that means the
widget/android/nsWindow.cpp:1232:      if (mSurfaceControl && !mSurface) {
widget/android/nsWindow.cpp:1233:        mSurface = java::SurfaceControlManager::GetInstance()->GetChildSurface(
widget/android/nsWindow.cpp:1234:            mSurfaceControl, mWidth, mHeight);
widget/android/nsWindow.cpp:1260:    if (mSurfaceControl) {
widget/android/nsWindow.cpp:1261:      // If we are using SurfaceControl then we must set the Surface to null
widget/android/nsWindow.cpp:1407:      mSurfaceControl = nullptr;
widget/android/nsWindow.cpp:1454:      jni::Object::Param aSurfaceControl) {
widget/android/nsWindow.cpp:1467:      mSurfaceControl =
widget/android/nsWindow.cpp:1468:          java::sdk::SurfaceControl::GlobalRef::From(aSurfaceControl);
widget/android/nsWindow.cpp:1470:    if (mSurfaceControl) {
widget/android/nsWindow.cpp:1471:      // When using SurfaceControl, we create a child Surface to render in to
widget/android/nsWindow.cpp:1475:      mSurface = java::SurfaceControlManager::GetInstance()->GetChildSurface(
widget/android/nsWindow.cpp:1476:          mSurfaceControl, mWidth, mHeight);
widget/android/nsWindow.cpp:1561:      if (mSurfaceControl) {
widget/android/nsWindow.cpp:1562:        java::SurfaceControlManager::GetInstance()->RemoveSurface(
widget/android/nsWindow.cpp:1563:            mSurfaceControl);
widget/android/nsWindow.cpp:1764:    res = AHardwareBuffer_lock(aHardwareBuffer->GetNativeBuffer(),
widget/android/nsWindow.cpp:1776:      AHardwareBuffer_unlock(aHardwareBuffer->GetNativeBuffer(), nullptr);
widget/android/moz.build:78:    "SurfaceControlManager",
widget/android/bindings/SurfaceTexture-classes.txt:3:<init>(Landroid/view/SurfaceControl;)V = stubName:FromSurfaceControl, exceptionMode:abort
widget/android/bindings/SurfaceTexture-classes.txt:4:[android.view.SurfaceControl = exceptionMode:nsresult]
ipc/chromium/src/third_party/libevent/android/event2/event-config.h:27:#if __ANDROID_API__ >= 21
media/libcubeb/README.md:23:| AAudio            | Tier-1          | Android >= 8       | Main Android backend for most devices            |
media/libcubeb/README.md:91:**Android**: Use with Android NDK. AAudio requires API level 26+.
media/libcubeb/0001-disable-aaudio-before-android-31.patch:12: #include <aaudio/AAudio.h>
media/libcubeb/0001-disable-aaudio-before-android-31.patch:31:+  if (android_get_device_api_level() <= 30) {
media/libcubeb/0001-disable-aaudio-before-android-31.patch:35:   if (!AAudioLibrary::get().load()) {
media/libcubeb/src/cubeb_aaudio.cpp:13:#include <aaudio/AAudio.h>
media/libcubeb/src/cubeb_aaudio.cpp:35:#define WRAP(x) AAudioLibrary::get().x
media/libcubeb/src/cubeb_aaudio.cpp:37:  X(AAudio_convertResultToText)                                                \
media/libcubeb/src/cubeb_aaudio.cpp:38:  X(AAudio_convertStreamStateToText)                                           \
media/libcubeb/src/cubeb_aaudio.cpp:39:  X(AAudio_createStreamBuilder)                                                \
media/libcubeb/src/cubeb_aaudio.cpp:40:  X(AAudioStreamBuilder_openStream)                                            \
media/libcubeb/src/cubeb_aaudio.cpp:41:  X(AAudioStreamBuilder_setChannelCount)                                       \
media/libcubeb/src/cubeb_aaudio.cpp:42:  X(AAudioStreamBuilder_setBufferCapacityInFrames)                             \
media/libcubeb/src/cubeb_aaudio.cpp:43:  X(AAudioStreamBuilder_setDirection)                                          \
media/libcubeb/src/cubeb_aaudio.cpp:44:  X(AAudioStreamBuilder_setFormat)                                             \
media/libcubeb/src/cubeb_aaudio.cpp:45:  X(AAudioStreamBuilder_setSharingMode)                                        \
media/libcubeb/src/cubeb_aaudio.cpp:46:  X(AAudioStreamBuilder_setPerformanceMode)                                    \
media/libcubeb/src/cubeb_aaudio.cpp:47:  X(AAudioStreamBuilder_setSampleRate)                                         \
media/libcubeb/src/cubeb_aaudio.cpp:48:  X(AAudioStreamBuilder_delete)                                                \
media/libcubeb/src/cubeb_aaudio.cpp:49:  X(AAudioStreamBuilder_setDataCallback)                                       \
media/libcubeb/src/cubeb_aaudio.cpp:50:  X(AAudioStreamBuilder_setErrorCallback)                                      \
media/libcubeb/src/cubeb_aaudio.cpp:51:  X(AAudioStream_close)                                                        \
media/libcubeb/src/cubeb_aaudio.cpp:52:  X(AAudioStream_read)                                                         \
media/libcubeb/src/cubeb_aaudio.cpp:53:  X(AAudioStream_requestStart)                                                 \
media/libcubeb/src/cubeb_aaudio.cpp:54:  X(AAudioStream_requestPause)                                                 \
media/libcubeb/src/cubeb_aaudio.cpp:55:  X(AAudioStream_getTimestamp)                                                 \
media/libcubeb/src/cubeb_aaudio.cpp:56:  X(AAudioStream_requestFlush)                                                 \
media/libcubeb/src/cubeb_aaudio.cpp:57:  X(AAudioStream_requestStop)                                                  \
media/libcubeb/src/cubeb_aaudio.cpp:58:  X(AAudioStream_getPerformanceMode)                                           \
media/libcubeb/src/cubeb_aaudio.cpp:59:  X(AAudioStream_getSharingMode)                                               \
media/libcubeb/src/cubeb_aaudio.cpp:60:  X(AAudioStream_getBufferSizeInFrames)                                        \
media/libcubeb/src/cubeb_aaudio.cpp:61:  X(AAudioStream_getBufferCapacityInFrames)                                    \
media/libcubeb/src/cubeb_aaudio.cpp:62:  X(AAudioStream_getSampleRate)                                                \
media/libcubeb/src/cubeb_aaudio.cpp:63:  X(AAudioStream_waitForStateChange)                                           \
media/libcubeb/src/cubeb_aaudio.cpp:64:  X(AAudioStream_getFramesRead)                                                \
media/libcubeb/src/cubeb_aaudio.cpp:65:  X(AAudioStream_getState)                                                     \
media/libcubeb/src/cubeb_aaudio.cpp:66:  X(AAudioStream_getFramesWritten)                                             \
media/libcubeb/src/cubeb_aaudio.cpp:67:  X(AAudioStream_getFramesPerBurst)                                            \
media/libcubeb/src/cubeb_aaudio.cpp:68:  X(AAudioStream_setBufferSizeInFrames)                                        \
media/libcubeb/src/cubeb_aaudio.cpp:69:  X(AAudioStreamBuilder_setInputPreset)                                        \
media/libcubeb/src/cubeb_aaudio.cpp:70:  X(AAudioStreamBuilder_setUsage)                                              \
media/libcubeb/src/cubeb_aaudio.cpp:71:  X(AAudioStreamBuilder_setFramesPerDataCallback)
media/libcubeb/src/cubeb_aaudio.cpp:73:class AAudioLibrary {
media/libcubeb/src/cubeb_aaudio.cpp:75:  static AAudioLibrary & get()
media/libcubeb/src/cubeb_aaudio.cpp:77:    static AAudioLibrary singleton;
media/libcubeb/src/cubeb_aaudio.cpp:88:    libaaudio = dlopen("libaaudio.so", RTLD_NOW);
media/libcubeb/src/cubeb_aaudio.cpp:89:    if (!libaaudio) {
media/libcubeb/src/cubeb_aaudio.cpp:90:      LOG("AAudio: Failed to open libaaudio.so: %s", dlerror());
media/libcubeb/src/cubeb_aaudio.cpp:96:  x = reinterpret_cast<decltype(::x) *>(dlsym(libaaudio, #x));                 \
media/libcubeb/src/cubeb_aaudio.cpp:98:    LOG("AAudio: Failed to load symbol %s: %s", #x, dlerror());                \
media/libcubeb/src/cubeb_aaudio.cpp:99:    dlclose(libaaudio);                                                        \
media/libcubeb/src/cubeb_aaudio.cpp:100:    libaaudio = nullptr;                                                       \
media/libcubeb/src/cubeb_aaudio.cpp:118:  AAudioLibrary() = default;
media/libcubeb/src/cubeb_aaudio.cpp:120:  ~AAudioLibrary()
media/libcubeb/src/cubeb_aaudio.cpp:122:    if (libaaudio) {
media/libcubeb/src/cubeb_aaudio.cpp:123:      dlclose(libaaudio);
media/libcubeb/src/cubeb_aaudio.cpp:127:  AAudioLibrary(const AAudioLibrary &) = delete;
media/libcubeb/src/cubeb_aaudio.cpp:128:  AAudioLibrary & operator=(const AAudioLibrary &) = delete;
media/libcubeb/src/cubeb_aaudio.cpp:130:  void * libaaudio = nullptr;
media/libcubeb/src/cubeb_aaudio.cpp:175:struct AAudioTimingInfo {
media/libcubeb/src/cubeb_aaudio.cpp:192: * `AAudioTimingInfo.output_frame_index` will restart from zero after
media/libcubeb/src/cubeb_aaudio.cpp:270:  // have already been written to AAudio since the first initialization.
media/libcubeb/src/cubeb_aaudio.cpp:340:  triple_buffer<AAudioTimingInfo> timing_info;
media/libcubeb/src/cubeb_aaudio.cpp:342:  AAudioStream * ostream{};
media/libcubeb/src/cubeb_aaudio.cpp:343:  AAudioStream * istream{};
media/libcubeb/src/cubeb_aaudio.cpp:398:wait_for_state_change(AAudioStream * aaudio_stream,
media/libcubeb/src/cubeb_aaudio.cpp:406:    aaudio_result_t res = WRAP(AAudioStream_waitForStateChange)(
media/libcubeb/src/cubeb_aaudio.cpp:410:      LOG("AAudioStream_waitForStateChange: %s",
media/libcubeb/src/cubeb_aaudio.cpp:411:          WRAP(AAudio_convertResultToText)(res));
media/libcubeb/src/cubeb_aaudio.cpp:420:      WRAP(AAudio_convertStreamStateToText)(new_state));
media/libcubeb/src/cubeb_aaudio.cpp:459:    WRAP(AAudioStream_requestStop)(stm->istream);
media/libcubeb/src/cubeb_aaudio.cpp:465:    WRAP(AAudioStream_requestStop)(stm->ostream);
media/libcubeb/src/cubeb_aaudio.cpp:478:        WRAP(AAudio_convertStreamStateToText)(istate),
media/libcubeb/src/cubeb_aaudio.cpp:479:        WRAP(AAudio_convertStreamStateToText)(ostate));
media/libcubeb/src/cubeb_aaudio.cpp:575:          WRAP(AAudio_convertStreamStateToText)(istate));
media/libcubeb/src/cubeb_aaudio.cpp:585:          WRAP(AAudio_convertStreamStateToText)(ostate));
media/libcubeb/src/cubeb_aaudio.cpp:602:        int64_t read = WRAP(AAudioStream_getFramesRead)(stm->ostream);
media/libcubeb/src/cubeb_aaudio.cpp:625:        aaudio_result_t res = WRAP(AAudioStream_requestStop)(stm->ostream);
media/libcubeb/src/cubeb_aaudio.cpp:627:          LOG("AAudioStream_requestStop: %s",
media/libcubeb/src/cubeb_aaudio.cpp:628:              WRAP(AAudio_convertResultToText)(res));
media/libcubeb/src/cubeb_aaudio.cpp:635:        aaudio_result_t res = WRAP(AAudioStream_requestStop)(stm->istream);
media/libcubeb/src/cubeb_aaudio.cpp:637:          LOG("AAudioStream_requestStop: %s",
media/libcubeb/src/cubeb_aaudio.cpp:638:              WRAP(AAudio_convertResultToText)(res));
media/libcubeb/src/cubeb_aaudio.cpp:745:      // AAudioStream_waitForStateChange is just sleeping with regular
media/libcubeb/src/cubeb_aaudio.cpp:747:      // https://android.googlesource.com/platform/frameworks/av/+/refs/heads/master/media/libaaudio/src/core/AudioStream.cpp
media/libcubeb/src/cubeb_aaudio.cpp:770:  // NOTE: we might get more, AAudio docs don't specify anything.
media/libcubeb/src/cubeb_aaudio.cpp:845:  AAudioStream * stream = is_output ? stm->ostream : stm->istream;
media/libcubeb/src/cubeb_aaudio.cpp:849:                                ? WRAP(AAudioStream_getFramesWritten)(stream)
media/libcubeb/src/cubeb_aaudio.cpp:850:                                : WRAP(AAudioStream_getFramesRead)(stream);
media/libcubeb/src/cubeb_aaudio.cpp:857:  auto result = WRAP(AAudioStream_getTimestamp)(stream, CLOCK_MONOTONIC,
media/libcubeb/src/cubeb_aaudio.cpp:860:    LOG("AAudioStream_getTimestamp failure for %s: %s",
media/libcubeb/src/cubeb_aaudio.cpp:862:        WRAP(AAudio_convertResultToText)(result));
media/libcubeb/src/cubeb_aaudio.cpp:890:  AAudioTimingInfo info = {};
media/libcubeb/src/cubeb_aaudio.cpp:900:          WRAP(AAudioStream_getFramesWritten)(stm->ostream);
media/libcubeb/src/cubeb_aaudio.cpp:918:// an invalid state. Seems like an AAudio bug/bad documentation.
media/libcubeb/src/cubeb_aaudio.cpp:922:aaudio_duplex_data_cb(AAudioStream * astream, void * user_data,
media/libcubeb/src/cubeb_aaudio.cpp:931:  int istate = WRAP(AAudioStream_getState)(stm->istream);
media/libcubeb/src/cubeb_aaudio.cpp:932:  int ostate = WRAP(AAudioStream_getState)(stm->ostream);
media/libcubeb/src/cubeb_aaudio.cpp:950:  // The aaudio docs state that AAudioStream_read must not be called on
media/libcubeb/src/cubeb_aaudio.cpp:956:      WRAP(AAudioStream_read)(stm->istream, stm->in_buf.data(), num_frames, 0);
media/libcubeb/src/cubeb_aaudio.cpp:959:      LOG("AAudioStream_read: %s (reinitializing)",
media/libcubeb/src/cubeb_aaudio.cpp:960:          WRAP(AAudio_convertResultToText)(in_num_frames));
media/libcubeb/src/cubeb_aaudio.cpp:967:    LOG("AAudioStream_read: %s",
media/libcubeb/src/cubeb_aaudio.cpp:968:        WRAP(AAudio_convertResultToText)(in_num_frames));
media/libcubeb/src/cubeb_aaudio.cpp:978:  // This can happen shortly after starting the stream. AAudio might immediately
media/libcubeb/src/cubeb_aaudio.cpp:980:  // block AAudioStream_read (passing a timeout > 0) but that leads to issues
media/libcubeb/src/cubeb_aaudio.cpp:984:  // in the AAudio duplex stream code example.
media/libcubeb/src/cubeb_aaudio.cpp:986:    // LOG("AAudioStream_read returned not enough frames: %ld instead of %d",
media/libcubeb/src/cubeb_aaudio.cpp:1006:    stm->drain_target.store(WRAP(AAudioStream_getFramesWritten)(stm->ostream) +
media/libcubeb/src/cubeb_aaudio.cpp:1022:aaudio_output_data_cb(AAudioStream * astream, void * user_data,
media/libcubeb/src/cubeb_aaudio.cpp:1031:  int ostate = WRAP(AAudioStream_getState)(stm->ostream);
media/libcubeb/src/cubeb_aaudio.cpp:1059:    stm->drain_target.store(WRAP(AAudioStream_getFramesWritten)(stm->ostream) +
media/libcubeb/src/cubeb_aaudio.cpp:1075:aaudio_input_data_cb(AAudioStream * astream, void * user_data,
media/libcubeb/src/cubeb_aaudio.cpp:1084:  int istate = WRAP(AAudioStream_getState)(stm->istream);
media/libcubeb/src/cubeb_aaudio.cpp:1163:      total_frames += WRAP(AAudioStream_getFramesWritten)(stm->ostream);
media/libcubeb/src/cubeb_aaudio.cpp:1166:      total_frames += WRAP(AAudioStream_getFramesWritten)(stm->istream);
media/libcubeb/src/cubeb_aaudio.cpp:1178:          WRAP(AAudio_convertResultToText)(err));
media/libcubeb/src/cubeb_aaudio.cpp:1191:            WRAP(AAudio_convertResultToText)(err));
media/libcubeb/src/cubeb_aaudio.cpp:1202:aaudio_error_cb(AAudioStream * astream, void * user_data, aaudio_result_t error)
media/libcubeb/src/cubeb_aaudio.cpp:1214:  LOG("AAudio error callback: %s", WRAP(AAudio_convertResultToText)(error));
media/libcubeb/src/cubeb_aaudio.cpp:1221:realize_stream(AAudioStreamBuilder * sb, const cubeb_stream_params * params,
media/libcubeb/src/cubeb_aaudio.cpp:1222:               AAudioStream ** stream, unsigned * frame_size)
media/libcubeb/src/cubeb_aaudio.cpp:1228:  WRAP(AAudioStreamBuilder_setSampleRate)
media/libcubeb/src/cubeb_aaudio.cpp:1230:  WRAP(AAudioStreamBuilder_setChannelCount)
media/libcubeb/src/cubeb_aaudio.cpp:1247:  WRAP(AAudioStreamBuilder_setFormat)(sb, fmt);
media/libcubeb/src/cubeb_aaudio.cpp:1248:  res = WRAP(AAudioStreamBuilder_openStream)(sb, stream);
media/libcubeb/src/cubeb_aaudio.cpp:1250:    LOG("AAudio device doesn't support output format %d", fmt);
media/libcubeb/src/cubeb_aaudio.cpp:1257:    WRAP(AAudioStreamBuilder_setSampleRate)(sb, AAUDIO_UNSPECIFIED);
media/libcubeb/src/cubeb_aaudio.cpp:1258:    res = WRAP(AAudioStreamBuilder_openStream)(sb, stream);
media/libcubeb/src/cubeb_aaudio.cpp:1267:    LOG("AAudioStreamBuilder_openStream: %s",
media/libcubeb/src/cubeb_aaudio.cpp:1268:        WRAP(AAudio_convertResultToText)(res));
media/libcubeb/src/cubeb_aaudio.cpp:1313:      res = WRAP(AAudioStream_requestStop)(stm->ostream);
media/libcubeb/src/cubeb_aaudio.cpp:1315:        LOG("AAudioStreamBuilder_requestStop: %s",
media/libcubeb/src/cubeb_aaudio.cpp:1316:            WRAP(AAudio_convertResultToText)(res));
media/libcubeb/src/cubeb_aaudio.cpp:1320:    WRAP(AAudioStream_close)(stm->ostream);
media/libcubeb/src/cubeb_aaudio.cpp:1328:      res = WRAP(AAudioStream_requestStop)(stm->istream);
media/libcubeb/src/cubeb_aaudio.cpp:1330:        LOG("AAudioStreamBuilder_requestStop: %s",
media/libcubeb/src/cubeb_aaudio.cpp:1331:            WRAP(AAudio_convertResultToText)(res));
media/libcubeb/src/cubeb_aaudio.cpp:1335:    WRAP(AAudioStream_close)(stm->istream);
media/libcubeb/src/cubeb_aaudio.cpp:1365:  AAudioStreamBuilder * sb;
media/libcubeb/src/cubeb_aaudio.cpp:1366:  res = WRAP(AAudio_createStreamBuilder)(&sb);
media/libcubeb/src/cubeb_aaudio.cpp:1368:    LOG("AAudio_createStreamBuilder: %s",
media/libcubeb/src/cubeb_aaudio.cpp:1369:        WRAP(AAudio_convertResultToText)(res));
media/libcubeb/src/cubeb_aaudio.cpp:1375:    void operator()(AAudioStreamBuilder * sb)
media/libcubeb/src/cubeb_aaudio.cpp:1377:      WRAP(AAudioStreamBuilder_delete)(sb);
media/libcubeb/src/cubeb_aaudio.cpp:1381:  std::unique_ptr<AAudioStreamBuilder, StreamBuilderDestructor> sbPtr(sb);
media/libcubeb/src/cubeb_aaudio.cpp:1383:  WRAP(AAudioStreamBuilder_setErrorCallback)(sb, aaudio_error_cb, stm);
media/libcubeb/src/cubeb_aaudio.cpp:1385:  AAudioStream_dataCallback in_data_callback{};
media/libcubeb/src/cubeb_aaudio.cpp:1386:  AAudioStream_dataCallback out_data_callback{};
media/libcubeb/src/cubeb_aaudio.cpp:1400:  LOG("AAudio setting exclusive share mode for stream");
media/libcubeb/src/cubeb_aaudio.cpp:1401:  WRAP(AAudioStreamBuilder_setSharingMode)(sb, AAUDIO_SHARING_MODE_EXCLUSIVE);
media/libcubeb/src/cubeb_aaudio.cpp:1405:    LOG("AAudio setting low latency mode for stream");
media/libcubeb/src/cubeb_aaudio.cpp:1406:    WRAP(AAudioStreamBuilder_setPerformanceMode)
media/libcubeb/src/cubeb_aaudio.cpp:1409:    LOG("AAudio setting power saving mode for stream");
media/libcubeb/src/cubeb_aaudio.cpp:1410:    WRAP(AAudioStreamBuilder_setPerformanceMode)
media/libcubeb/src/cubeb_aaudio.cpp:1422:    WRAP(AAudioStreamBuilder_setUsage)(sb, output_preset);
media/libcubeb/src/cubeb_aaudio.cpp:1423:    WRAP(AAudioStreamBuilder_setDirection)(sb, AAUDIO_DIRECTION_OUTPUT);
media/libcubeb/src/cubeb_aaudio.cpp:1424:    WRAP(AAudioStreamBuilder_setDataCallback)(sb, out_data_callback, stm);
media/libcubeb/src/cubeb_aaudio.cpp:1432:    int rate = WRAP(AAudioStream_getSampleRate)(stm->ostream);
media/libcubeb/src/cubeb_aaudio.cpp:1434:        WRAP(AAudioStream_getFramesPerBurst)(stm->ostream);
media/libcubeb/src/cubeb_aaudio.cpp:1436:        WRAP(AAudioStream_getPerformanceMode)(stm->ostream);
media/libcubeb/src/cubeb_aaudio.cpp:1438:        WRAP(AAudioStream_getBufferSizeInFrames)(stm->ostream);
media/libcubeb/src/cubeb_aaudio.cpp:1439:    LOG("AAudio output stream default buffer size: %d",
media/libcubeb/src/cubeb_aaudio.cpp:1444:      // Only tune when AAudio actually granted low-latency mode; if it
media/libcubeb/src/cubeb_aaudio.cpp:1445:      // downgraded (e.g. Bluetooth routing), trust AAudio's default.
media/libcubeb/src/cubeb_aaudio.cpp:1450:          WRAP(AAudioStream_setBufferSizeInFrames)(
media/libcubeb/src/cubeb_aaudio.cpp:1452:      LOG("AAudio output stream buffer size requested: %d, actual: %d",
media/libcubeb/src/cubeb_aaudio.cpp:1460:    LOG("AAudio output stream sharing mode: %d",
media/libcubeb/src/cubeb_aaudio.cpp:1461:        WRAP(AAudioStream_getSharingMode)(stm->ostream));
media/libcubeb/src/cubeb_aaudio.cpp:1462:    LOG("AAudio output stream performance mode: %d", output_performance_mode);
media/libcubeb/src/cubeb_aaudio.cpp:1463:    LOG("AAudio output stream buffer capacity: %d",
media/libcubeb/src/cubeb_aaudio.cpp:1464:        WRAP(AAudioStream_getBufferCapacityInFrames)(stm->ostream));
media/libcubeb/src/cubeb_aaudio.cpp:1465:    LOG("AAudio output stream buffer size: %d",
media/libcubeb/src/cubeb_aaudio.cpp:1467:    LOG("AAudio output stream burst size: %d", output_burst_frames);
media/libcubeb/src/cubeb_aaudio.cpp:1468:    LOG("AAudio output stream sample-rate: %d", rate);
media/libcubeb/src/cubeb_aaudio.cpp:1489:    WRAP(AAudioStreamBuilder_setInputPreset)(sb, input_preset);
media/libcubeb/src/cubeb_aaudio.cpp:1490:    WRAP(AAudioStreamBuilder_setDirection)(sb, AAUDIO_DIRECTION_INPUT);
media/libcubeb/src/cubeb_aaudio.cpp:1491:    WRAP(AAudioStreamBuilder_setDataCallback)(sb, in_data_callback, stm);
media/libcubeb/src/cubeb_aaudio.cpp:1498:    int rate = WRAP(AAudioStream_getSampleRate)(stm->istream);
media/libcubeb/src/cubeb_aaudio.cpp:1500:        WRAP(AAudioStream_getFramesPerBurst)(stm->istream);
media/libcubeb/src/cubeb_aaudio.cpp:1502:        WRAP(AAudioStream_getBufferCapacityInFrames)(stm->istream);
media/libcubeb/src/cubeb_aaudio.cpp:1504:        WRAP(AAudioStream_getBufferSizeInFrames)(stm->istream);
media/libcubeb/src/cubeb_aaudio.cpp:1505:    LOG("AAudio input stream default buffer size: %d",
media/libcubeb/src/cubeb_aaudio.cpp:1512:          WRAP(AAudioStream_setBufferSizeInFrames)(stm->istream,
media/libcubeb/src/cubeb_aaudio.cpp:1514:      LOG("AAudio input stream buffer size requested: %d, actual: %d",
media/libcubeb/src/cubeb_aaudio.cpp:1520:    LOG("AAudio input stream burst size: %d", input_burst_frames);
media/libcubeb/src/cubeb_aaudio.cpp:1521:    LOG("AAudio input stream sharing mode: %d",
media/libcubeb/src/cubeb_aaudio.cpp:1522:        WRAP(AAudioStream_getSharingMode)(stm->istream));
media/libcubeb/src/cubeb_aaudio.cpp:1523:    LOG("AAudio input stream performance mode: %d",
media/libcubeb/src/cubeb_aaudio.cpp:1524:        WRAP(AAudioStream_getPerformanceMode)(stm->istream));
media/libcubeb/src/cubeb_aaudio.cpp:1525:    LOG("AAudio input stream buffer capacity: %d", input_buffer_capacity);
media/libcubeb/src/cubeb_aaudio.cpp:1526:    LOG("AAudio input stream buffer size: %d", input_final_buffer_size_frames);
media/libcubeb/src/cubeb_aaudio.cpp:1527:    LOG("AAudio input stream sample-rate: %d", rate);
media/libcubeb/src/cubeb_aaudio.cpp:1537:    LOG("AAudio input buffer allocated: %d frames", input_initial_frames);
media/libcubeb/src/cubeb_aaudio.cpp:1671:                                     ? WRAP(AAudioStream_getState)(stm->istream)
media/libcubeb/src/cubeb_aaudio.cpp:1674:                                     ? WRAP(AAudioStream_getState)(stm->ostream)
media/libcubeb/src/cubeb_aaudio.cpp:1677:      WRAP(AAudio_convertStreamStateToText)(istate),
media/libcubeb/src/cubeb_aaudio.cpp:1678:      WRAP(AAudio_convertStreamStateToText)(ostate));
media/libcubeb/src/cubeb_aaudio.cpp:1702:    ostate = WRAP(AAudioStream_getState)(stm->ostream);
media/libcubeb/src/cubeb_aaudio.cpp:1714:    istate = WRAP(AAudioStream_getState)(stm->istream);
media/libcubeb/src/cubeb_aaudio.cpp:1731:    res = WRAP(AAudioStream_requestStart)(stm->istream);
media/libcubeb/src/cubeb_aaudio.cpp:1733:      LOG("AAudioStream_requestStart (istream): %s",
media/libcubeb/src/cubeb_aaudio.cpp:1734:          WRAP(AAudio_convertResultToText)(res));
media/libcubeb/src/cubeb_aaudio.cpp:1741:    res = WRAP(AAudioStream_requestStart)(stm->ostream);
media/libcubeb/src/cubeb_aaudio.cpp:1743:      LOG("AAudioStream_requestStart (ostream): %s",
media/libcubeb/src/cubeb_aaudio.cpp:1744:          WRAP(AAudio_convertResultToText)(res));
media/libcubeb/src/cubeb_aaudio.cpp:1814:                                     ? WRAP(AAudioStream_getState)(stm->istream)
media/libcubeb/src/cubeb_aaudio.cpp:1817:                                     ? WRAP(AAudioStream_getState)(stm->ostream)
media/libcubeb/src/cubeb_aaudio.cpp:1820:      WRAP(AAudio_convertStreamStateToText)(istate),
media/libcubeb/src/cubeb_aaudio.cpp:1821:      WRAP(AAudio_convertStreamStateToText)(ostate));
media/libcubeb/src/cubeb_aaudio.cpp:1870:    res = WRAP(AAudioStream_requestPause)(stm->ostream);
media/libcubeb/src/cubeb_aaudio.cpp:1872:      LOG("AAudioStream_requestPause (ostream): %s",
media/libcubeb/src/cubeb_aaudio.cpp:1873:          WRAP(AAudio_convertResultToText)(res));
media/libcubeb/src/cubeb_aaudio.cpp:1880:    // AAudio input streams don't support pause - use stop instead.
media/libcubeb/src/cubeb_aaudio.cpp:1882:    res = WRAP(AAudioStream_requestStop)(stm->istream);
media/libcubeb/src/cubeb_aaudio.cpp:1884:      LOG("AAudioStream_requestStop (istream): %s",
media/libcubeb/src/cubeb_aaudio.cpp:1885:          WRAP(AAudio_convertResultToText)(res));
media/libcubeb/src/cubeb_aaudio.cpp:1945:  AAudioStream * stream = stm->ostream ? stm->ostream : stm->istream;
media/libcubeb/src/cubeb_aaudio.cpp:1955:    *position = init_position + WRAP(AAudioStream_getFramesRead)(stream);
media/libcubeb/src/cubeb_aaudio.cpp:1977:  AAudioTimingInfo info = stm->timing_info.read();
media/libcubeb/src/cubeb_aaudio.cpp:1978:  LOGV("AAudioTimingInfo idx:%lu tstamp:%lu latency:%u",
media/libcubeb/src/cubeb_aaudio.cpp:2012:  AAudioTimingInfo info = stm->timing_info.read();
media/libcubeb/src/cubeb_aaudio.cpp:2034:  AAudioTimingInfo info = stm->timing_info.read();
media/libcubeb/src/cubeb_aaudio.cpp:2051:dummy_callback(AAudioStream * stream, void * userData, void * audioData,
media/libcubeb/src/cubeb_aaudio.cpp:2058:static AAudioStream *
media/libcubeb/src/cubeb_aaudio.cpp:2061:  AAudioStreamBuilder * streamBuilder;
media/libcubeb/src/cubeb_aaudio.cpp:2063:  res = WRAP(AAudio_createStreamBuilder)(&streamBuilder);
media/libcubeb/src/cubeb_aaudio.cpp:2065:    LOG("init_dummy_stream: AAudio_createStreamBuilder: %s",
media/libcubeb/src/cubeb_aaudio.cpp:2066:        WRAP(AAudio_convertResultToText)(res));
media/libcubeb/src/cubeb_aaudio.cpp:2069:  WRAP(AAudioStreamBuilder_setDataCallback)
media/libcubeb/src/cubeb_aaudio.cpp:2071:  WRAP(AAudioStreamBuilder_setPerformanceMode)
media/libcubeb/src/cubeb_aaudio.cpp:2074:  AAudioStream * stream;
media/libcubeb/src/cubeb_aaudio.cpp:2075:  res = WRAP(AAudioStreamBuilder_openStream)(streamBuilder, &stream);
media/libcubeb/src/cubeb_aaudio.cpp:2077:    LOG("init_dummy_stream: AAudioStreamBuilder_openStream %s",
media/libcubeb/src/cubeb_aaudio.cpp:2078:        WRAP(AAudio_convertResultToText)(res));
media/libcubeb/src/cubeb_aaudio.cpp:2081:  WRAP(AAudioStreamBuilder_delete)(streamBuilder);
media/libcubeb/src/cubeb_aaudio.cpp:2087:destroy_dummy_stream(AAudioStream * stream)
media/libcubeb/src/cubeb_aaudio.cpp:2089:  WRAP(AAudioStream_close)(stream);
media/libcubeb/src/cubeb_aaudio.cpp:2096:  AAudioStream * stream = init_dummy_stream();
media/libcubeb/src/cubeb_aaudio.cpp:2103:  *latency_frames = WRAP(AAudioStream_getFramesPerBurst)(stream);
media/libcubeb/src/cubeb_aaudio.cpp:2115:  AAudioStream * stream = init_dummy_stream();
media/libcubeb/src/cubeb_aaudio.cpp:2121:  *rate = WRAP(AAudioStream_getSampleRate)(stream);
media/libcubeb/src/cubeb_aaudio.cpp:2162:  if (android_get_device_api_level() <= 30) {
media/libcubeb/src/cubeb_aaudio.cpp:2166:  if (!AAudioLibrary::get().load()) {
media/libcubeb/src/cubeb_opensl.cpp:673:#if (__ANDROID_API__ >= ANDROID_VERSION_LOLLIPOP)
media/libcubeb/src/cubeb_opensl.cpp:702:#if (__ANDROID_API__ >= ANDROID_VERSION_LOLLIPOP)
media/libcubeb/src/cubeb_opensl.cpp:874:#if defined(__ANDROID__) && (__ANDROID_API__ >= ANDROID_VERSION_LOLLIPOP)
media/libcubeb/src/cubeb_opensl.cpp:966:#if defined(__ANDROID__) && (__ANDROID_API__ >= ANDROID_VERSION_LOLLIPOP)
```

## 5. Patch Target Mapping (`0001`–`0011`)

| Patch | Status | Key Target Paths | Required Action |
| :--- | :--- | :--- | :--- |
| `0001` | Unguarded | `build/moz.configure/android-sdk.configure:160`, `build/moz.configure/android-ndk.configure:35-37` | Lower `min_sdk_version` and `min_android_version()` floor from `26` to `23`. |
| `0002` | Unguarded | `mobile/android/geckoview/build.gradle:26`, `mobile/android/geckoview_example/build.gradle:15`, root Gradle `project.ext.minSdkVersion` | Ensure GeckoView and example Gradle/Manifest `minSdk` resolves to `23`. |
| `0003` | Verify/Patch | `build/moz.configure/android-ndk.configure`, `build/moz.configure/toolchain.configure`, `config/makefiles/rust.mk` | Enforce `armv7a-linux-androideabi23`, `__ANDROID_API__=23`, and Rust sysroot `23`. |
| `0004` | Unguarded | `mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/ExampleCrashHandler.java:60,130-135`, `GeckoViewActivity.java:906,1200-1209` | Wrap `NotificationChannel` creation and channel-ID builders in `SDK_INT >= Build.VERSION_CODES.O`. |
| `0005` | Unguarded | `mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java:997-1241`, `Autofill.java:466-518` | Guard `AutofillManager`, `AutofillValue`, `ViewStructure.setAutofillId`, and `view.getAutofillId()` behind `SDK_INT >= O` with API 23 no-op fallbacks. |
| `0006` | Mixed | `mobile/android/geckoview/src/main/java/org/mozilla/geckoview/CrashHandler.java:396` (`GeckoJavaSampler.java:805` already uses `ContextCompat.startForegroundService`) | Guard `context.startForegroundService(intent)` in `CrashHandler.java` with `SDK_INT >= O` fallback to `startService(intent)`. |
| `0007` | Unguarded | `mobile/android/geckoview/src/main/java/org/mozilla/gecko/GeckoAppShell.java:934`, `mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/GeckoViewActivity.java:516` | Guard `display.isHdr()` behind `SDK_INT >= N` and `PictureInPictureParams` behind `SDK_INT >= O`. |
| `0008` | Unguarded Native | `widget/android/nsWindow.cpp:1764,1776` (`SurfaceControl` paths gated via `SDK_INT >= 29`) | Gate/dlsym `AHardwareBuffer_lock` and `AHardwareBuffer_unlock` (API 26 `libnativewindow.so`). |
| `0009` | Already Dynamic / Verify | `media/libcubeb/src/cubeb_aaudio.cpp` (`dlopen("libaaudio.so")` + `android_get_device_api_level() <= 30`) | Verify zero hard-linked `libaaudio.so` and audit `ASharedMemory` / `/dev/ashmem` usage in `ipc/chromium/` and `mozglue/` post-build. |
| `0010` | Post-Compile Audit | C++/NSS/Bionic symbols across all built `.so` binaries | Catch any API 24–26 strong undefined Bionic symbols via `scripts/audit-symbols.sh` and shim with API 23 fallbacks. |
| `0011` | Post-Compile Audit | `third_party/rust/` crates targeting `armv7-linux-androideabi` | Catch any API 24+ libc symbols emitted by Rust via `scripts/audit-symbols.sh`; note zero `VERSION_CODES.O`/`N` guards remain in `geckoview` Java code. |
