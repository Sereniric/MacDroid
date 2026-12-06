# MacDroid Implementation Summary

## Overview

MacDroid is a local-network communication project connecting a macOS FastAPI backend with a native Android application. It uses Zeroconf/NSD discovery and HTTP APIs for pairing, file transfers, clipboard synchronization, and connection status.

## Implemented

### macOS Backend

- FastAPI and Uvicorn server with a backward-compatible root endpoint.
- Health, device, status, and capability endpoints.
- Zeroconf advertising for `_macdroid._tcp.local.` with protocol and application metadata.
- Graceful mDNS startup and shutdown.
- Pairing requests with independent polling secrets, a five-minute expiry, and loopback-only Mac-host approval/rejection commands.
- Bearer-token authentication with SHA-256 token storage on the macOS side.
- Paired-device listing and unpairing.
- Authenticated file listing, multipart upload, streaming download, and deletion.
- Filename sanitization, duplicate filename suffixes, bounded upload request sizes, symlink rejection, and path traversal protection.
- Clipboard get/update endpoints with change identifiers and origin handling.
- Transfer status storage and cancellation reporting.
- Structured logging and centralized structured HTTP errors.
- Environment configuration for port, data directory, upload limit, and log level.

### Android Application

- Native Kotlin Android activity and NSD discovery implementation.
- Automatic discovery of multiple MacDroid services and network-change handling.
- Resolved host/address/port display.
- HTTP connection testing.
- Android pairing request/status workflow; the Android app cannot approve requests.
- AES-GCM encrypted bearer token and pairing poll-secret storage using an Android Keystore key, with migration from the old plaintext token preference.
- Android Storage Access Framework file selection.
- File upload to the macOS backend with progress reporting.
- File listing and download from the macOS backend.
- Manual text clipboard synchronization.
- Connection, transfer, and clipboard status feedback in the native UI.

### macOS Launcher

- Double-clickable `macdroid-server.command` launcher.
- Automatic virtual-environment creation and dependency installation.
- Explicit errors for missing Python, virtual-environment setup failures, dependency failures, and Uvicorn startup failures.
- Configurable HTTP port through `MACDROID_PORT`.

### Build and Environment

- Android Gradle Plugin 8.13.2 and Gradle wrapper 8.14.8.
- Java 17 source/target compatibility and Kotlin JVM target 17.
- Eclipse Temurin 17 installed locally for building.
- Android SDK 36 with existing build tools.
- Debug APK successfully generated from a clean Android build.
- Root and Android ignore rules for generated artifacts, private credentials, and macOS metadata.

## Tests and Verification

- Backend tests cover remote approval rejection, host approval, request expiration/rejection, scoped token retrieval, authentication, file path/symlink handling, upload bounds, clipboard authorization, mDNS hostname validation, and local IPv4 discovery.
- The macOS launcher was syntax checked and tested live on an alternate port.
- `/health` returned a valid success response and Zeroconf registration completed.
- Android resources, Kotlin, Java packaging, DEX, and APK packaging completed in a successful build.
- Android app and Keystore instrumentation tests compile. Keystore tests require an Android device/emulator to execute.

## Current Limitations

- Local HTTP is cleartext and vulnerable to network interception; it is not production TLS.
- Android clipboard synchronization is manual and limited to foreground activity behavior.
- Host approval is restricted to loopback and provided by a CLI, not a native macOS approval window. Any local process on the Mac can call that API.
- The Android UI is a native single-activity interface rather than a multi-screen Material 3 architecture.
- Transfer pause/resume and a background transfer service are not implemented.
- Android Keystore instrumentation tests are present but have not been run on a device in this environment.
- No automatic Android background sync/transfer service or Android unpair UI is implemented.
