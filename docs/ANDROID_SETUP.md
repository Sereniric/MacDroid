# Android setup

Requirements: JDK 17 and an Android SDK including API 36.

On macOS with Homebrew:

```bash
brew install --cask temurin@17
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
export ANDROID_HOME="$HOME/Library/Android/sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
```

The Android Gradle plugin in this project requires Java 17. Java 21 or newer is not required for this build configuration. Verify:

```bash
java -version
adb version
```

```bash
cd android
./gradlew assembleDebug
```

Install on a device:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Both devices must share the same local network or a supported hotspot. The app requires Internet, network-state, Wi-Fi-state, and multicast permissions. Clipboard synchronization operates only while the app is active and is explicitly triggered by the Synchronize clipboard action. Android background clipboard restrictions and cleartext local HTTP behavior are documented in the security page.
