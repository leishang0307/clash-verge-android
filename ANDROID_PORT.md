# Android Port Build Guide

This repository contains the Clash Verge Rev 2.6.0 Android port with an in-process `mihomo` core (via `gomobile`), Android `VpnService` + ongoing status-bar notification, and responsive mobile UI.

## In-Repo Vendored Dependencies (`vendor/`)

- `vendor/sysproxy`: adds `src/android.rs` no-op bindings so the `guard` feature compiles on Android.
- `vendor/tauri-plugin-mihomo`: adds the minimal `android/` Gradle library module (`build.gradle.kts` + `AndroidManifest.xml`) required by Tauri's Android Gradle subproject setup.

## Binary Prerequisites (Not Committed to Git)

Large prebuilt binaries and release signing material are excluded via `.gitignore` and must be prepared locally before assembling an APK:

### 1. In-Process mihomo Core (`libmihomo.aar`)

Build from `github.com/metacubex/mihomo` (`v1.19.35`, with `lib/lib.go` using `route.SetEmbedMode`) via `gomobile`:

```bash
gomobile bind -tags "with_gvisor,cmfa" -ldflags="-s -w" \
  -target=android/arm64 -androidapi 24 \
  -o libmihomo.aar ./lib
```

Optional but recommended: unpack the `.aar`, run NDK `llvm-strip --strip-unneeded jni/arm64-v8a/libgojni.so`, repack with `jar cfM`, and place the resulting file at:

```text
src-tauri/gen/android/app/libs/libmihomo.aar
```

### 2. Geo Databases (`assets/geo/`)

Place the mihomo Geo databases at:

```text
src-tauri/gen/android/app/src/main/assets/geo/Country.mmdb
src-tauri/gen/android/app/src/main/assets/geo/geoip.dat
src-tauri/gen/android/app/src/main/assets/geo/geosite.dat
```

On first launch, `ClashVpnPlugin.extractGeoAssets` extracts them into the writable app data directory.

### 3. Release Signing (`keystore.properties`, Optional)

`src-tauri/gen/android/app/build.gradle.kts` loads release signing credentials from (in order):

1. `CLASH_VERGE_KEYSTORE_PROPERTIES` environment variable (absolute path to a `.properties` file), or
2. `src-tauri/gen/android/keystore.properties` (gitignored).

Format of `keystore.properties` (never commit this file or your `.jks` keystore):

```properties
storeFile=/path/to/your-release.jks
storePassword=CHANGE_ME
keyAlias=your-key-alias
keyPassword=CHANGE_ME
```

If no `keystore.properties` is found, `assembleUniversalRelease` logs a warning and falls back to the Android debug keystore.

## Build Steps (`arm64-v8a` Release)

> **Windows note**: Keep the build checkout under an ASCII-only path (or directory junction) so NDK `clang`/`ld.lld` and Android Gradle Plugin do not encounter non-ASCII path issues.

1. **Build frontend**:
   ```bash
   pnpm install
   pnpm run typecheck && pnpm run web:build
   ```
2. **Build and strip Rust `cdylib` (`aarch64-linux-android`)**:
   ```bash
   NDKBIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/<host>/bin"
   export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$NDKBIN/clang"
   export CC_aarch64_linux_android="$NDKBIN/aarch64-linux-android24-clang"
   export AR_aarch64_linux_android="$NDKBIN/llvm-ar"
   cargo build -p clash-verge --target aarch64-linux-android --release
   mkdir -p src-tauri/gen/android/app/src/main/jniLibs/arm64-v8a
   cp target/aarch64-linux-android/release/libapp_lib.so \
      src-tauri/gen/android/app/src/main/jniLibs/arm64-v8a/libapp_lib.so
   "$NDKBIN/llvm-strip" \
      --strip-unneeded src-tauri/gen/android/app/src/main/jniLibs/arm64-v8a/libapp_lib.so
   ```
3. **Assemble APK via Gradle**:
   ```bash
   cd src-tauri/gen/android
   ./gradlew --no-configuration-cache assembleUniversalRelease \
     -x :app:rustBuildArm64Release \
     -PabiList=arm64-v8a -ParchList=arm64 -PtargetList=aarch64
   ```

The output APK is written to:
`src-tauri/gen/android/app/build/outputs/apk/universal/release/app-universal-release.apk`
