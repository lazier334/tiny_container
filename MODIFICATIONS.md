# Modifications (tc417 mod)

This repository is a modified version of
[tiny_container](https://github.com/Cateners/tiny_container) (GPLv3),
distributed under the same license. The original copyright notices are kept.

## Build identity

- `applicationId` / `namespace`: `com.fct.tc4` → `com.fct.tc417`
- App name: `Tiny Container` → `Tiny Container 17` / `小小容器17`
- `versionCode` 4 → 5, `versionName` `4.2.3` → `4.2.3-mod.1`
- Shortcut intent action: `com.fct.tc4.action.SHORTCUT` → `com.fct.tc417.action.SHORTCUT`

## Functional changes

1. **Android 17 local network permission**
   - `AndroidManifest.xml`: added
     `<uses-permission android:name="android.permission.ACCESS_LOCAL_NETWORK" />`.
   - `ui/misc/LocalNetworkAccess.kt`: helper for checking / requesting the
     permission and opening the app settings page.
   - `MainActivity`: requests the permission on first launch on API 37+.
   - `SettingsViewModel` / `SettingsFragment`: new "Local Network Access"
     action item (API 37+ only).
   - `ContainerMainFragment`: one-time hint when a container starts without the
     permission.
   - New strings in `values/strings.xml` and `values-zh-rCN/strings.xml`.

   Reason: since Android 17, apps targeting SDK 37 must hold the
   `ACCESS_LOCAL_NETWORK` runtime permission to accept inbound TCP connections
   from the local network. The container runs under the app's UID (proot), so
   the grant also covers sshd / web servers started inside the container.

2. **Auto-update check**
   - Disabled by default (`Global.autoCheckUpdate` default `false`).
   - `UpdateChecker.API_URL` and the update banner link point to a placeholder
     repository; replace them with your own fork if you publish builds.

3. **Force stop button (container card)**
   - `tc4_view_container_card.xml` and its `layout-w600dp` variant: a "force
     stop" button next to "launch".
   - `ui/misc/ContainerProcessCleaner.kt`: records the container process group
     at launch, kills it on demand, then scans `/proc` for remaining same-UID
     processes whose command line references the container directory.
   - `ContainerMainViewModel.exitContainer()` uses the same recorded group as a
     fallback when the user already typed `exit` and the session pid is gone.
   - Useful when the container terminal is stuck at "process completed - press
     Enter" or a restart fails because old sshd/web processes still hold ports.

## Not modified

proot / rootfs handling, native JNI code, X11/VNC/webview features, container
export/import logic.

## Build config

- `gradle/wrapper/gradle-wrapper.properties`: `networkTimeout` raised from
  10s to 120s so the wrapper can download the Gradle distribution on slow
  connections.
- `BUILD-AND-INSTALL.md` documents the toolchain versions, signing keystore and
  how to rebuild/install this mod.
