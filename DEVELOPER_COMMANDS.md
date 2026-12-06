# MacDroid Developer Commands

Use the project root `/Users/apple/Projects/MacDroid` unless a command says otherwise. These commands do not publish or commit anything.

## 1. Start the macOS backend

From the project root:

```bash
.venv/bin/python -m uvicorn server:app --host 0.0.0.0 --port 8000
```

Starts the local backend and advertises MacDroid over mDNS. Stop with `Ctrl+C`. Alternatively, double-click `macdroid-server.command` to create the environment and install requirements as needed.

## 2. Activate the Python virtual environment

From the project root:

```bash
source .venv/bin/activate
```

Use when running Python and pytest commands interactively. Leave the environment with `deactivate`.

## 3. Install Python dependencies

From the project root:

```bash
python3 -m venv .venv
.venv/bin/python -m pip install -r requirements.txt
```

Use for a first setup or after requirements change. Creating an existing virtual environment again is unnecessary; pip can be rerun in it to install updated dependencies.

## 4. Run backend tests

From the project root:

```bash
.venv/bin/python -m pytest -q
```

Use before backend changes or release preparation. This runs the repository's backend and mDNS tests.

## 5. Approve or reject a pairing request on the Mac

From the project root, while the backend is running:

```bash
.venv/bin/python server.py pairing pending
.venv/bin/python server.py pairing approve REQUEST_ID
# or:
.venv/bin/python server.py pairing reject REQUEST_ID
```

Use the pending command to inspect requests, then run one decision command on the Mac after verifying the device. Approval/rejection endpoints accept loopback connections only. Android cannot approve its own request; after host approval it must use **Check pairing status**. Requests expire after five minutes. Any local process on the Mac can call localhost, so this is not OS-user authentication.

## 6. Check Java 17

From any directory in this configured environment:

```bash
export JAVA_HOME="$HOME/.jdks/temurin17/Contents/Home"
export PATH="$JAVA_HOME/bin:$PATH"
java -version
```

Use before Gradle commands. Confirm the reported major version is 17. The installed JDK is user-scoped; if it is absent, install a compatible Temurin 17 JDK first.

## 7. Load release credentials

From the project root or `android/`:

```bash
set -a
. "$HOME/.macdroid/release.env"
set +a
```

Loads the existing external environment file into the current shell so Gradle can read `MACDROID_KEYSTORE_PATH`, `MACDROID_KEYSTORE_PASSWORD`, `MACDROID_KEY_ALIAS`, and `MACDROID_KEY_PASSWORD`. This sources shell code, so only use a trusted owner-controlled file. Never print the file or variable values.

Keep the keystore outside this repository and back it up securely in a separate protected location. Losing it can prevent future updates signed with the same application identity. Never commit the keystore or passwords.

## 8. Build a debug APK

From the Android project directory:

```bash
cd /Users/apple/Projects/MacDroid/android
./gradlew assembleDebug
```

Use for local development/testing. This produces a debug-signed APK and is not a Play Store or public release artifact.

## 9. Build a signed release APK

From the Android project directory, after setting Java and loading the external credentials:

```bash
cd /Users/apple/Projects/MacDroid/android
./gradlew clean assembleRelease
```

Use for a release build. Gradle only configures release signing when all four required environment variables are present and valid. Do not substitute the debug APK if signing fails.

## 10. Locate generated APKs

From the project root:

```bash
find android/app/build/outputs/apk -type f -name '*.apk' -print
```

Use after a build. Debug and release APKs are in separate variant directories; only `app-release.apk` built with the configured external keystore is the signed release output.

## 11. Verify APK signatures

From the project root:

```bash
"$HOME/Library/Android/sdk/build-tools/36.1.0/apksigner" verify --verbose --print-certs android/app/build/outputs/apk/release/app-release.apk
```

Use after building a release. Require successful verification and confirm the signer certificate fingerprint is the expected one. Never assume a release APK is signed from its filename alone.

## 12. Generate SHA-256 checksums

From the project root:

```bash
shasum -a 256 release/MacDroid-v0.1.0-android.apk > release/SHA256SUMS.txt
```

Use after copying the verified APK into the release asset directory. Recreate the checksum whenever the APK changes.

## 13. Install an APK using ADB

From the project root:

```bash
"$HOME/Library/Android/sdk/platform-tools/adb" install -r release/MacDroid-v0.1.0-android.apk
```

Use only when an Android device or emulator is connected. For a debug build, replace the path with `android/app/build/outputs/apk/debug/app-debug.apk`.

## 14. Check connected Android devices

From any directory:

```bash
"$HOME/Library/Android/sdk/platform-tools/adb" devices -l
```

Use before installing or running the application. An empty device list means installation verification cannot be performed.

## 15. Compile Android Keystore instrumentation tests

From the Android project directory:

```bash
./gradlew assembleDebug assembleDebugAndroidTest
```

Compiles the app and instrumentation test APK. To execute the tests on an attached device/emulator, use `./gradlew connectedDebugAndroidTest`; this requires a compatible connected Android runtime.

## 16. Clean Gradle build outputs

From the Android project directory:

```bash
./gradlew clean
```

Use to remove generated project build outputs before a clean verification build. This does not remove Gradle's user-level dependency cache.

## 17. Open the Android project in Android Studio

From the project root:

```bash
open -a "Android Studio" /Users/apple/Projects/MacDroid/android
```

Use to inspect, edit, or launch the native app through Android Studio. If Android Studio has a different application name or is not installed, open the `android/` directory through the IDE's Open Project dialog.

## 18. Prepare local release assets

After a signed build and signature verification, from the project root:

```bash
mkdir -p release
cp android/app/build/outputs/apk/release/app-release.apk release/MacDroid-v0.1.0-android.apk
shasum -a 256 release/MacDroid-v0.1.0-android.apk > release/SHA256SUMS.txt
```

Use to stage only the signed APK and its checksum alongside `RELEASE_NOTES.md` and `INSTALLATION.md`. Review the directory and ensure it contains no debug APK, credentials, keystore, caches, or project archive. These are local files only; publishing is a separate manual action.

## 19. Check Git status and review changes

From the project root:

```bash
git status --short
git --no-pager diff --check
git --no-pager diff
```

Use before making a manual commit. Review all intended and untracked files, and confirm no `.env`, `release.env`, keystore, passwords, build caches, or unrelated files are included. These commands do not commit or push.
