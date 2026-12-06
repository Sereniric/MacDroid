# MacDroid 0.1.0 Installation

## 1. Start the macOS backend

Requirements: Python 3.10 or newer.

```bash
python3 -m venv .venv
.venv/bin/pip install -r requirements.txt
.venv/bin/python -m uvicorn server:app --host 0.0.0.0 --port 8000
```

Alternatively, double-click `macdroid-server.command`. Keep the Mac and Android device on the same local network or Android hotspot.

Keep the Mac and Android device on the same trusted local network or Android hotspot. Do not expose the backend to the public internet; it currently uses cleartext HTTP.

## 2. Install the Android APK

When a signed release APK is supplied, install it with:

```bash
adb install -r MacDroid-v0.1.0-android.apk
```

The APK may also be installed manually on the device through the Android package installer.

Before installation, verify the APK signature:

```bash
"$ANDROID_HOME/build-tools/36.1.0/apksigner" verify --verbose MacDroid-v0.1.0-android.apk
```

## 3. Pair and transfer

1. Start the macOS backend.
2. Open MacDroid on Android.
3. Select the discovered Mac.
4. Test the HTTP connection.
5. Tap **Pair with this Mac**, then **Approve pending pairing** on Android.
6. Use **Select and upload a file** to send an Android file to the Mac.
7. Use **List Mac files** and **Download latest Mac file** to retrieve a file from the Mac.
8. Use **Synchronize clipboard** for manual text clipboard exchange while the app is foregrounded.

Pairing approval currently happens through the Android app; there is no independent Mac-side approval UI. Pair only on a trusted local network. The Android UI does not currently offer unpairing, pause/resume, or a transfer history screen.
