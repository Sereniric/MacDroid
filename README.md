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

The Android app discovers `_macdroid._tcp.` services, requests pairing, checks host approval status, transfers files, and manually synchronizes text clipboard content.

## How to use

### 1. Start the macOS backend

Connect the Mac and Android device to the same local network or an Android hotspot.

Double-click `macdroid-server.command` in the project folder. The launcher creates a Python virtual environment if needed, installs the dependencies, starts the backend on port `8000`, and advertises MacDroid over mDNS.

To start it manually instead:

```bash
python3 -m venv .venv
.venv/bin/pip install -r requirements.txt
.venv/bin/python -m uvicorn server:app --host 0.0.0.0 --port 8000
```

The backend is ready when the terminal shows that Uvicorn is running. Stop it with `Ctrl+C`; this unregisters the mDNS service and shuts down the server.

### 2. Install and open the Android app

Build and install the debug APK:

```bash
cd android
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Open **MacDroid** on the Android device. Keep the app running while discovering devices or using pairing and transfers. Android discovery only works over a network that allows local/multicast traffic.

### 3. Discover and pair with the Mac

1. On the Android device, wait for the Mac to appear under **Available Macs**.
2. Tap **Test HTTP connection** to confirm communication.
3. Tap **Pair with this Mac** to create a pairing request.
4. On the Mac, list and explicitly approve or reject the request from a terminal in the project root:

   ```bash
   .venv/bin/python server.py pairing pending
   .venv/bin/python server.py pairing approve REQUEST_ID
   # or
   .venv/bin/python server.py pairing reject REQUEST_ID
   ```

5. On Android, tap **Check pairing status**. The app receives the bearer token only after host approval and stores it encrypted with an AES-GCM key held by Android Keystore.

Pairing requests expire after five minutes. Host commands reach a loopback-only API; the MacDroid server must be running on the Mac. The Android UI cannot approve requests.

### 4. Transfer files

**Upload a file to the Mac**

1. Pair with the Mac first.
2. Tap **Select and upload a file**.
3. Choose a file through Android's file picker.
4. Wait for the upload progress and completion message.

**List and download Mac files**

1. Tap **List Mac files** to view files stored in the macOS upload directory.
2. Tap **Download latest Mac file**.
3. Choose the destination and filename in Android's file creator dialog.

### 5. Synchronize text clipboard content

1. Pair with the Mac.
2. Tap **Synchronize clipboard**.

The app sends the Android primary clipboard text to the Mac, or retrieves the Mac clipboard state when Android clipboard text is empty. Clipboard synchronization is manual and operates only while the Android app is supported by the current foreground lifecycle.

## Known limitations

- The backend uses cleartext HTTP on the local network; TLS is not configured.
- Pairing approval is controlled through a loopback-only host command, not a macOS GUI.
- Clipboard synchronization is manual and foreground-only; it is not a continuous background service.
- The Android app currently has a single-activity interface. Transfer pause/resume and background transfer notifications are not implemented.
- The current UI does not expose paired-device unpairing or a transfer-history screen.
- HTTP traffic is not encrypted. A trusted local network does not prevent interception by other network participants.
- Use MacDroid only on a trusted local network and do not expose its backend to the public internet.

### 6. Verify the backend

Open the following in a browser or use `curl`:

```bash
curl http://127.0.0.1:8000/health
curl http://127.0.0.1:8000/api/v1/device
```

`/health` should return an HTTP 200 response with `status: "ok"` and the protocol version.

## Android release APK

Debug builds can be generated without signing credentials:

```bash
cd android
./gradlew assembleDebug
```

The release build requires an externally supplied keystore. Do not place a keystore or password in the repository. See [docs/BUILD.md](docs/BUILD.md) for keystore creation and environment variable setup.
