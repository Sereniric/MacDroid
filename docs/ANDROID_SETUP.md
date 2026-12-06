# Android setup

Requirements: Android Studio or JDK 17 and an Android SDK including API 36.

```bash
cd android
./gradlew assembleDebug
```

Install on a device:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Both devices must share the same local network or a supported hotspot. The app requires Internet, network-state, Wi-Fi-state, and multicast permissions. Clipboard synchronization operates only while the app is active and is explicitly triggered by the Synchronize clipboard action. Android background clipboard restrictions and cleartext local HTTP behavior are documented in the security page.
