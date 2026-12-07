# Building from source

The build scripts were exercised on macOS with Python 3, Java 8 and Java 11, Android SDK Platform Tools, Android build-tools 27.0.3 and an Android NDK with an ARM64 Android API 26 compiler. The Android package targets API 33 and requires API 26 or newer. The APK contains ARM64 native libraries.

Set ANDROID_SDK_ROOT, ANDROID_NDK_ROOT, JAVA8_HOME and JAVA11_HOME if your tools are outside the script defaults. To override the Android build-tools version set ANDROID_BUILD_TOOLS.

~~~sh
python3 scripts/build.py
~~~

The build fetches pinned dependencies and speech models into .build-cache. You can supply an already downloaded, matching Moonshine model directory with MOONSHINE_MODEL_DIR. The output is **dist/monster-companion-0.19.60.apk**. By default this APK is signed with a local development key. Keep private keys and passwords out of the repository. Distribute public update APKs under a consistent release signing certificate.

The standard build runs command parsing, training UI policy, workout options and preview tests. The additional local Spotify tests use the development Robolectric environment:

~~~sh
python3 scripts/test-spotify-local-control.py
python3 scripts/test-spotify-mini-player.py
python3 scripts/test-standalone-spotify-local.py
~~~

These scripts depend on a locally prepared Robolectric classpath under .build-cache/native-render and JDK 21. That cache is generated outside the public source tree. No physical load test is part of the build.
