# NTSC-RS Android port

The Android client is a native Kotlin application. The original `ntsc-rs` Rust
crate remains the image-effects engine and is compiled as an Android ARM64 JNI
library. The desktop eframe/GStreamer application remains a separate target.

## Current implementation

- Native Android activity with a touch-first dark interface.
- Image import through Android's system Photo Picker (`ACTION_GET_CONTENT`).
- Preview, VHS / Composite / Color Bleed preset selection and intensity control.
- Rust JNI bridge calling the original `NtscEffect::apply_effect_to_buffer` API.
- PNG export through `MediaStore`; no broad storage permission is requested.
- GitHub Actions workflow builds an ARM64 debug APK and uploads it as an artifact.

## Build

The Android workflow is `.github/workflows/android-apk.yml`. Run it with
**Actions → Android APK → Run workflow**. It installs Java 17, Android SDK/NDK,
Rust's `aarch64-linux-android` target and `cargo-ndk`, then builds the native
library and packages the APK with Gradle.

For a local build, install Android Studio / SDK / NDK, Rust, and `cargo-ndk`:

```sh
cargo install cargo-ndk
cd crates/android-native
cargo ndk -t arm64-v8a -o ../../android/app/src/main/jniLibs build --release
cd ../../android
gradle assembleDebug
```

The APK is written to `android/app/build/outputs/apk/debug/app-debug.apk`.

## Scope and limitations

This first native Android client currently processes **still images**. It does
not yet decode, process, and re-encode video or audio. The desktop GUI's
GStreamer pipeline, timeline, render queue, and preset-file workflow have not
been ported to Android. The ARM64 build has not been executed in this
workspace, so the first CI run is required to validate JNI linking and Android
packaging before calling this installable.

Only `arm64-v8a` is configured initially, targeting modern 64-bit Android
phones. Add `armeabi-v7a` or `x86_64` after validating the Rust engine and NDK
builds for those ABIs.
