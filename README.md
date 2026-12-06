# MacDroid

MacDroid provides local-network discovery and communication between a macOS backend and a native Android application. It supports explicit pairing, bearer-token authentication, file uploads/downloads, clipboard synchronization, and transfer status reporting.

## Quick start

macOS:

```bash
python3 -m venv .venv
.venv/bin/pip install -r requirements.txt
.venv/bin/python -m uvicorn server:app --host 0.0.0.0 --port 8000
```

Double-click `macdroid-server.command` for a macOS launcher that creates the environment and installs dependencies automatically.

Android:

```bash
cd android
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The Android app discovers `_macdroid._tcp.` services, lets the user select a Mac, request and approve pairing, upload/open files, list Mac files, and synchronize text clipboard content.
