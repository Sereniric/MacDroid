# PROJECT: MacDroid — Complete Cross-Platform macOS ↔ Android Ecosystem

You are working on an existing project named MacDroid.

Your task is to transform the existing codebase into a complete, functional, polished cross-platform application for wireless communication and synchronization between macOS and Android.

This is NOT a request to create a prototype, mockup, or isolated feature.

Implement the complete application, including its backend, native Android application, communication protocol, security, synchronization, user interface, packaging, and documentation.

## 1. FIRST: INSPECT THE EXISTING PROJECT

Before making changes:

- Inspect the entire existing repository.
- Understand the FastAPI backend.
- Understand the existing Python Zeroconf implementation.
- Understand the Android Gradle configuration.
- Understand the existing Kotlin Android SDK architecture.
- Inspect MainActivity.kt, MacDroidNsdDiscovery.kt, MacDroidService.kt and MacDroidHttpClient.kt.
- Identify implemented features and missing functionality.
- Preserve working implementations.
- Do not unnecessarily replace existing architecture.
- Maintain compatibility with the existing MacDroid service discovery protocol.

Use the existing implementation as the foundation.

## 2. PRODUCT OBJECTIVE

MacDroid should provide:

1. Wireless device discovery.
2. Secure device pairing.
3. File transfer in both directions.
4. Clipboard synchronization in both directions.
5. Device information and connection monitoring.
6. File management and transfer history.
7. Automatic reconnection.
8. A polished native Android application.
9. A reliable macOS background server.
10. Easy installation and distribution.

The application should work over the same local network or Android hotspot without requiring internet access.

## 3. MACOS BACKEND

Maintain Python, FastAPI, Uvicorn and Zeroconf unless there is a compelling technical reason to change something.

Implement:

### Device discovery
- Advertise MacDroid through mDNS.
- Use a consistent service type and protocol.
- Advertise hostname, port and supported protocol version.
- Update advertisements when network interfaces change.
- Handle service shutdown cleanly.

### Device information API
Implement:
- GET /api/device
- GET /api/status
- GET /api/capabilities

Return structured JSON responses.

### Pairing and authentication
Implement:
- Secure initial pairing.
- User approval before accepting a new device.
- Unique device identifiers.
- Token-based authentication.
- Revocable paired-device credentials.
- Secure token storage.
- Authentication middleware.
- Protection against unauthorized API requests.

Do not rely on an IP address as device identity.

### File management API
Implement:
- File upload.
- File download.
- File metadata.
- File listing where appropriate.
- File deletion with user authorization.
- File size validation.
- Filename sanitization.
- Duplicate filename handling.
- Transfer cancellation.
- Transfer progress reporting.

Use streaming rather than loading entire large files into memory.

### Clipboard API
Implement:
- Clipboard synchronization endpoints.
- Clipboard content validation.
- Content type detection.
- Change identifiers.
- Loop prevention.
- Duplicate event prevention.

### Reliability
- Structured logging.
- Centralized exception handling.
- Request validation.
- Graceful shutdown.
- Connection monitoring.
- Configurable transfer limits.
- API versioning.
- Health checks.

## 4. ANDROID APPLICATION

Use the existing native Android SDK architecture and Kotlin implementation.

Do not replace the existing architecture with a WebView or a Python-based Android application.

### Device discovery
- Use Android NSD APIs.
- Discover MacDroid services automatically.
- Resolve service addresses and ports.
- Handle multiple discovered devices.
- Handle network changes.
- Handle discovery timeouts.
- Automatically reconnect when appropriate.

### Connection manager
Implement:
- Automatic connection attempts.
- Connection state management.
- Device information retrieval.
- Connection health monitoring.
- Bounded retry mechanism.
- Timeout handling.
- Proper coroutine lifecycle management.
- Cancellation of obsolete network operations.

### Pairing interface
Implement:
- Discovered device selection.
- Pairing request.
- Approval workflow.
- Authentication token handling.
- Paired device management.
- Unpair functionality.

### File transfer interface
Implement:
- Mac-to-Android downloads.
- Android-to-Mac uploads.
- File picker integration.
- Transfer progress.
- Transfer speed.
- Estimated remaining time where practical.
- Pause/resume where supported by the protocol.
- Cancellation.
- Retry after failure.
- Transfer queue.
- Transfer history.

Use Android Storage Access Framework where appropriate.

### Clipboard synchronization
Implement:
- Android clipboard monitoring within supported Android lifecycle restrictions.
- Synchronization with Mac clipboard.
- Content validation.
- Duplicate suppression.
- Origin tracking.
- Loop prevention.
- User-configurable synchronization.
- Clear permission and privacy explanations.

Do not silently bypass Android background-execution restrictions.

### Android notifications
Implement:
- Transfer started notification.
- Transfer progress notification.
- Transfer completed notification.
- Transfer failure notification.
- Foreground service when required for long-running transfers.
- Notification permission handling.

## 5. COMPLETE ANDROID UI

Build a polished native Android application.

Use modern Material 3 design and a maintainable UI architecture.

Create these screens:

### Dashboard
- MacDroid branding.
- Connection status.
- Connected Mac device.
- Device hostname.
- Operating system.
- Connection information.
- Quick file transfer actions.
- Clipboard synchronization status.

### Devices
- Discovered devices.
- Paired devices.
- Device information.
- Connection status.
- Pair and unpair actions.
- Manual reconnect.

### File Transfer
- Upload files to Mac.
- Download files from Mac.
- File selection.
- Transfer queue.
- Transfer progress.
- Completed and failed transfers.

### Clipboard
- Synchronization toggle.
- Last synchronized content preview.
- Synchronization status.
- Manual synchronization.
- Privacy controls.

### History
- Previous transfers.
- File names.
- Transfer direction.
- File sizes.
- Completion status.
- Timestamps.

### Settings
- Automatic connection.
- Clipboard synchronization.
- Notification preferences.
- Transfer preferences.
- Paired device management.
- Privacy and security.
- About MacDroid.

Requirements:
- Responsive layouts.
- Proper loading states.
- Empty states.
- Error states.
- Dark and light themes.
- Consistent navigation.
- No placeholder buttons.
- No fake functionality.

## 6. COMMUNICATION PROTOCOL

Establish a consistent API contract between macOS and Android.

Requirements:
- Versioned API.
- Structured JSON responses.
- Consistent error format.
- Authentication headers.
- File streaming.
- Transfer identifiers.
- Transfer status tracking.
- Connection timeout management.
- Request cancellation.
- Backward compatibility within the implemented protocol version.

Document every endpoint and its request/response format.

## 7. SECURITY

Security must be integrated into the architecture, not added as an afterthought.

Implement:
- Explicit device pairing.
- Authentication for protected endpoints.
- Secure credential storage.
- Input validation.
- File path traversal protection.
- File upload restrictions.
- Request size limits.
- Safe temporary-file handling.
- Authorization for file deletion.
- No hardcoded secrets.
- No credentials in logs.
- Cleartext HTTP only as a documented development/local-network limitation.

Design the production transport to support TLS or an appropriately authenticated encrypted local transport.

Do not claim that the application is production-secure without verifying the actual implementation.

## 8. MACOS APPLICATION EXPERIENCE

Create a practical macOS application experience.

Implement:
- Background server startup.
- Server status.
- Start/stop controls.
- Current network information.
- Paired device list.
- Transfer activity.
- Configuration management.
- Graceful shutdown.

Provide a macOS launcher or native application wrapper if feasible without destabilizing the existing backend.

Support launching the server without manually opening a terminal.

## 9. TESTING

Create comprehensive automated tests.

Backend:
- API tests.
- Authentication tests.
- Pairing tests.
- File upload/download tests.
- File validation tests.
- Clipboard tests.
- Error handling.
- Network-related behavior.

Android:
- Unit tests for models.
- HTTP client tests.
- Connection state tests.
- Discovery lifecycle tests.
- Transfer manager tests.
- Clipboard synchronization tests.

Integration:
- Android to Mac communication.
- Mac to Android file transfer.
- Authentication.
- Device reconnection.
- Multiple devices.
- Failure recovery.

Do not claim tests passed unless they were actually executed.


## 12. IMPLEMENTATION RULES

- Implement actual functionality, not mock interfaces.
- Do not leave TODOs for core functionality.
- Do not create duplicate classes or redundant modules.
- Reuse existing code where appropriate.
- Maintain clean separation of concerns.
- Use asynchronous networking.
- Avoid blocking the Android main thread.
- Avoid unnecessary dependencies.
- Handle lifecycle and resource cleanup correctly.
- Keep macOS and Android implementations compatible.
- Do not break currently working mDNS discovery.
- Do not introduce breaking API changes without updating both platforms.

If a feature cannot be completed because of platform restrictions or missing credentials, implement the supported portion and document the exact limitation.

## 13. FINAL VERIFICATION

Before considering the project complete:

1. Run all backend tests.
2. Build the Android debug APK.
3. Build the Android release variant where signing configuration permits.
4. Verify API contracts.
5. Verify file transfer in both directions.
6. Verify pairing and authentication.
7. Verify clipboard synchronization within platform restrictions.
8. Check repository cleanliness.
9. Verify installation instructions.

## 10. LOCAL BUILD AND RELEASE PREPARATION

Prepare MacDroid for local installation and testing.

### Android
- Correct application ID.
- Proper versioning.
- Debug build configuration.
- Release build configuration.
- APK generation.
- Signing configuration using externally supplied credentials.
- Debug and release build separation.
- Runtime permission handling.
- Appropriate application metadata and icon.
- Verify APK installation compatibility.

### APK Deliverables

If the environment supports Android builds:

1. Generate a debug APK.
2. Generate a release APK if signing configuration is available.
3. Place generated APK files in a clearly organized local output directory.
4. Provide their exact file paths.
5. Verify that the APK files exist and are valid build outputs.
6. Report build errors and unresolved dependencies.

Do not invent signing credentials or commit private keys.

If release signing credentials are unavailable, generate the debug APK and prepare the release build configuration without pretending that a signed release APK was produced.

### macOS
- Installation instructions.
- Launch scripts.
- Configuration instructions.
- Dependency management.
- Background server startup.
- Graceful shutdown.

## 11. PROJECT DOCUMENTATION

Create the following documentation inside the local project:

- README.md
- docs/ARCHITECTURE.md
- docs/API.md
- docs/ANDROID_SETUP.md
- docs/MACOS_SETUP.md
- docs/SECURITY.md
- docs/BUILD.md

Documentation must describe the actual implementation.

Include:
- Android build instructions.
- APK generation commands.
- macOS backend setup.
- Dependency installation.
- Configuration.
- API contracts.
- Security architecture.
- Known limitations.

Do not include GitHub publishing instructions or repository release workflows.

## 12. IMPLEMENTATION RULES

- Implement actual functionality, not mock interfaces.
- Do not leave TODOs for core functionality.
- Reuse existing architecture where appropriate.
- Maintain clean separation of concerns.
- Use asynchronous networking.
- Avoid blocking the Android main thread.
- Handle lifecycle and resource cleanup correctly.
- Avoid unnecessary dependencies.
- Maintain compatibility between Android and macOS.
- Preserve working mDNS discovery.
- Do not introduce breaking API changes without updating both platforms.

If a feature cannot be completed because of platform restrictions or missing credentials, implement the supported portion and document the exact limitation.

## 13. FINAL VERIFICATION

Before considering the project complete:

1. Run all backend tests.
2. Build the Android debug APK.
3. Build the release variant where possible.
4. Verify API contracts.
5. Verify file transfer in both directions.
6. Verify pairing and authentication.
7. Verify clipboard synchronization within platform restrictions.
8. Verify APK output files.
9. Verify installation instructions.
10. Report actual test and build results.

Do not claim successful verification without executing the relevant tests.

## 14. FINAL DELIVERABLES

Provide the following locally:

- Complete updated source code.
- Working Android application.
- Working macOS backend.
- Debug APK.
- Release APK if signing is configured.
- Project documentation.
- Automated test results.
- Build results.
- List of implemented features.
- List of remaining limitations.

### STRICT EXCLUSION: GITHUB

Do not:
- Create a GitHub repository.
- Push code to GitHub.
- Create GitHub releases.
- Upload APKs to GitHub.
- Configure GitHub Actions.
- Create CI/CD workflows.
- Publish packages or artifacts online.
- Modify remote repository settings.
- Perform any remote publishing operation.

GitHub management, repository cleanup, commits, tags, release creation and APK distribution will be handled manually by the project owner.

Keep all project outputs local.

The objective is to deliver a fully implemented and locally buildable MacDroid application, with APK artifacts ready for manual testing and distribution.