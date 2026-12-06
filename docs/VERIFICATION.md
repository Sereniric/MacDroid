# Verification Report

Date: 2026-12-06

## Backend verification

- Backend test command: `.venv/bin/python -m pytest -q`
- Result: **10 passed, 1 deprecation warning** (Starlette reports that its current `httpx` test client integration is deprecated).
- Coverage includes host-controlled pairing and request expiry/rejection, token delivery and acknowledgement, authentication, file upload/download/delete and path validation, transfer ownership, upload limits, and clipboard authentication.
- A separate local integration check passed for the documented host CLI commands: list pending, approve, reject, poll status, and acknowledge token delivery.

## macOS launcher verification

- Launcher syntax check: `zsh -n macdroid-server.command` passed.
- Live launch check used port `18080`.
- Result: the launcher created or reused `.venv`, installed requirements, started Uvicorn, registered `MacDroid` with Zeroconf, and returned `200 {"status":"ok","protocol_version":"1"}` from `/health`.
- Shutdown: a `SIGTERM` test stopped Uvicorn and completed application shutdown.
- Error handling: missing Python, virtual-environment creation failure, dependency installation failure, and Uvicorn startup failure now print explicit errors.

## Android toolchain

- Java: Temurin 17.0.21.1 installed as a user-scoped prebuilt JDK at `/Users/apple/.jdks/temurin17/Contents/Home`.
- Temurin cask status: the Homebrew cask downloaded successfully but could not complete its macOS installer because the session had no usable administrator credential. The equivalent Eclipse Temurin 17 x64 archive was installed locally without sudo.
- JDK: JDK 17 is required for the Android Gradle plugin and Kotlin JVM target.
- Android SDK: found at `$HOME/Library/Android/sdk`.
- Android SDK API levels: `android-36` and `android-36.1` are present.
- Android build tools: `35.0.0`, `36.1.0`, and `37.0.0` are present.
- Gradle: wrapper version `8.14.8`; detected Java `17.0.21.1` and started successfully.
- `openjdk@17` formula installation was not used for the successful environment.

On macOS, install JDK 17 and configure the environment. The Homebrew cask normally requires administrator approval:

```bash
brew install --cask temurin@17
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
export ANDROID_HOME="$HOME/Library/Android/sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
java -version
```

Then verify the project:

```bash
cd android
./gradlew assembleDebug
```

## Existing APK

- Debug APK path: `android/app/build/outputs/apk/debug/app-debug.apk`
- Debug APK size: `902111` bytes
- Debug APK modification time: `2026-12-06 21:27:19 +0530`
- Preserved release APK path: `release/MacDroid-v0.1.0-android.apk`
- Preserved release APK size: `682100` bytes
- Correspondence of either APK to the current Android source: **unverified**. Android source has changed since the APKs were generated; this security-hardening task deliberately did not rebuild or modify APKs.
- Signature status of the preserved release APK was not re-verified during this task.

## Android build status

- A previous debug build completed successfully before the current Android security changes.
- `assembleDebug` and `assembleDebugAndroidTest` compiled the current Android source and instrumentation tests successfully during this hardening pass.
- Android instrumentation tests were **not executed** because no device or emulator was available.
- No APK build was performed in the final verification pass, and no release APK was generated or modified.
- The current-source relationship of the existing APKs therefore remains **unverified**.

## Known unresolved limitations

- Android clipboard synchronization is explicitly triggered and operates only within supported foreground activity behavior.
- Local HTTP transport is cleartext; TLS is not configured.
- The existing Android UI is a native activity with functional discovery/pairing/file/clipboard actions, but it is not a multi-screen Material 3 component architecture.
- A macOS native approval window and background transfer service are not implemented.
- Pause/resume is not implemented in the transfer protocol.
- Android Keystore instrumentation tests are present but require a connected device or emulator to run.
- Local-network HTTP remains cleartext and is vulnerable to interception or modification by other network participants.
- No signed release output was verified during this security-hardening pass.
