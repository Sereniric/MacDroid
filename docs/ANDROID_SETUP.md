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

Both devices must share the same local network or a supported hotspot. The app requires Internet, network-state, Wi-Fi-state, and multicast permissions.

## Pair and use the app

1. Start the backend on the Mac and wait for it to appear in the Android app.
2. Select **Pair with this Mac** on Android.
3. On the Mac, run `.venv/bin/python server.py pairing pending` from the project root. Verify the device name and request ID.
4. On the Mac, run `.venv/bin/python server.py pairing approve REQUEST_ID` or `reject REQUEST_ID`.
5. On Android, select **Check pairing status**. The app receives the token only after approval and stores it encrypted with an AES-GCM key managed by Android Keystore.
6. Use **Select and upload a file** to upload; use **List Mac files** and **Download latest Mac file** to download.
7. **Synchronize clipboard** manually exchanges text while the app is in the foreground.

Requests expire after five minutes. Existing plaintext pairing tokens in app preferences are migrated the first time the credential store reads them; after encrypted persistence succeeds, the plaintext preference is removed. If the Keystore key is missing/invalidated or encrypted data is corrupted, the app clears unreadable credentials and pairing must be repeated.

Clipboard synchronization is manual and Android background restrictions are respected. HTTP is cleartext and provides no protection from network interception; use only on a trusted local network.
