# MacDroid 0.1.0 Installation

## macOS backend

Requirements: Python 3.10 or newer.

```bash
python3 -m venv .venv
.venv/bin/pip install -r requirements.txt
.venv/bin/python -m uvicorn server:app --host 0.0.0.0 --port 8000
```

Alternatively, double-click `macdroid-server.command`. Keep the Mac and Android device on the same local network or Android hotspot.

## Android APK

When a signed release APK is supplied, install it with:

```bash
adb install -r MacDroid-0.1.0-release.apk
```

The APK may also be installed manually on the device through the Android package installer.

Before installation, verify the APK signature:

```bash
"$ANDROID_HOME/build-tools/36.1.0/apksigner" verify --verbose MacDroid-0.1.0-release.apk
```

## Pair and transfer

1. Start the macOS backend.
2. Open MacDroid on Android.
3. Select the discovered Mac.
4. Test the HTTP connection.
5. Request pairing and approve the pending pairing request.
6. Use the Android file and clipboard actions.

HTTP is cleartext and should be limited to a trusted local network.
