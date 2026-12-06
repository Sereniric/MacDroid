# Master Prompt: Complete Development of MacDroid (Android + macOS)

I want to develop my existing project, **MacDroid**, into a complete Android-to-macOS communication application.

The project consists of two independent applications:
1. **MacDroid for macOS:** A backend/service running on the Mac.
2. **MacDroid for Android:** A native Android application that discovers and communicates with the Mac.

Your responsibility is to inspect the existing codebase, understand its architecture, identify incomplete components, and develop the complete integrated application.

Do not treat this as a fresh project. Build upon the existing implementation.

---

## 1. Understand the Existing Project

Before writing or modifying code:

- Inspect the complete repository and all available project files.
- Examine the existing macOS backend and Android project.
- Understand the current architecture, dependencies, APIs, networking implementation, and UI.
- Identify implemented, partially implemented, and missing functionality.
- Identify compatibility issues between Android and macOS.
- Prepare a technical assessment of the existing implementation.

### Existing verified functionality

The following functionality has already been implemented and tested:

- FastAPI backend running on macOS.
- Backend accessible over the local network.
- Android-to-Mac HTTP communication verified.
- Zeroconf-based mDNS advertisement implemented on macOS.
- MacDroid service discovery verified using macOS DNS-SD.
- Service type: `_macdroid._tcp.local.`
- Backend running on port `8000`.

Preserve these working components unless a demonstrable technical issue requires modification.

---

## 2. Define the Complete Product Architecture

Design a clear architecture covering both platforms.

### macOS application
- Backend service management.
- Local network communication.
- mDNS service advertisement.
- Device connection management.
- File receiving and sending infrastructure.
- Clipboard synchronization infrastructure.
- Connection status and logging.
- Secure communication and device authorization.

### Android application
- Native Android application.
- Network discovery using Android `NsdManager`.
- Mac service resolution.
- Connection management.
- Device pairing and authorization.
- File browsing and transfer interface.
- Clipboard synchronization interface.
- Transfer progress and connection status.
- Error handling and reconnection.

Keep the two applications modular and maintain a clearly defined communication protocol.

---

## 3. Implement Core Networking and Discovery

Complete the end-to-end discovery workflow.

Expected workflow:

1. MacDroid starts on macOS.
2. The backend starts successfully.
3. The Mac advertises its service using mDNS.
4. Android discovers the service using NSD.
5. Android resolves the service hostname, IP address, and port.
6. Android establishes an HTTP connection with the Mac.
7. Both applications display the connection status.

Requirements:
- Handle service disappearance and rediscovery.
- Handle network changes.
- Handle multiple Mac devices.
- Avoid hardcoded IP addresses.
- Handle connection failures gracefully.
- Keep discovery separate from application communication.

---

## 4. Implement Device Pairing and Security

Implement a reliable mechanism to authorize devices.

Requirements:
- Device identification.
- Pairing request and approval.
- Secure device authorization.
- Persistent trusted-device management.
- Ability to disconnect or revoke trusted devices.
- Protection against unauthorized access.
- Input validation and secure API handling.

Do not assume that being connected to the same Wi-Fi network automatically means a device is trusted.

---

## 5. Implement File Transfer

Develop a complete file-transfer system between Android and macOS.

Required capabilities:
- Android to Mac file transfer.
- Mac to Android file transfer.
- Multiple file selection.
- Transfer progress.
- Transfer cancellation.
- Transfer error handling.
- File metadata handling.
- Appropriate storage permissions and access handling.
- Clear destination selection.
- Transfer history.

Design the transfer protocol to support larger files without unnecessarily loading entire files into memory.

---

## 6. Implement Clipboard Synchronization

Develop clipboard synchronization between the two platforms.

Requirements:
- Android-to-Mac clipboard transfer.
- Mac-to-Android clipboard transfer.
- User-controlled synchronization.
- Clear permission handling.
- Prevention of synchronization loops.
- Appropriate handling of background restrictions on Android.
- Clear indication when clipboard access is unavailable.

Respect Android platform restrictions. Do not rely on unsupported background clipboard access.

---

## 7. Develop the Android Application

Complete the Android application using the existing project structure and appropriate native Android technologies.

Requirements:
- Clean and intuitive user interface.
- Device discovery screen.
- Discovered Mac devices list.
- Connection and pairing interface.
- File transfer screen.
- Transfer progress interface.
- Clipboard synchronization controls.
- Device management.
- Settings and permissions.
- Loading, empty, success, and error states.

Technical requirements:
- Use native Android NSD through `NsdManager`.
- Follow modern Android development practices.
- Handle runtime permissions correctly.
- Respect Android background execution and storage restrictions.
- Use appropriate asynchronous networking.
- Handle Activity and application lifecycle correctly.
- Avoid blocking the main thread.

Do not replace the existing Android architecture without a technical reason.

---

## 8. Develop the macOS Application

Complete the existing macOS implementation.

Requirements:
- Reliable backend startup and shutdown.
- mDNS service registration and cleanup.
- Connection and trusted-device management.
- File transfer endpoints.
- Clipboard synchronization endpoints.
- Configuration management.
- Logging and error handling.
- Secure API access.
- Appropriate macOS integration and permission handling.

Evaluate whether the existing FastAPI backend should remain a standalone service or be packaged and managed through a native macOS application. Explain the trade-offs before making architectural changes.

---

## 9. Define a Shared Communication Protocol

Both applications must follow the same API contract.

Establish:
- API endpoint definitions.
- Request and response structures.
- Device identification format.
- Pairing protocol.
- File transfer protocol.
- Clipboard synchronization protocol.
- Error response format.
- Connection lifecycle.
- API versioning.

Maintain API documentation so both applications remain compatible.

Do not independently implement incompatible communication formats on Android and macOS.

---

## 10. Testing and Validation

Test the complete application, not just individual components.

Required test scenarios:

- Mac backend startup.
- mDNS advertisement.
- Android NSD discovery.
- Service resolution.
- Android-to-Mac connection.
- Pairing and authorization.
- File transfer in both directions.
- Clipboard synchronization.
- Multiple discovered devices.
- Network disconnection and reconnection.
- Application restart.
- Permission denial.
- Invalid requests and failed transfers.

Where possible, implement automated tests for backend APIs and protocol behavior.

Clearly distinguish functionality that has been tested on real devices from functionality that has only been tested through mocks or simulations.

---

## 11. Documentation and Release Preparation

Prepare the project for eventual public distribution.

Deliver:
- Complete project README.
- Architecture documentation.
- Android build instructions.
- macOS backend installation and startup instructions.
- API documentation.
- Configuration instructions.
- Troubleshooting guide.
- Version management.
- Release build configuration.
- Android signed APK generation.
- GitHub Actions workflow for building and publishing releases.

Never expose signing keys, passwords, or other secrets in the repository.

Do not publish a GitHub release without my approval.

---

## Development Rules

1. Inspect before implementing.
2. Preserve working functionality.
3. Do not rewrite the entire project unnecessarily.
4. Do not implement everything in one massive change.
5. Divide development into clearly defined phases.
6. Explain architectural decisions before making major changes.
7. Keep Android and macOS implementations synchronized through a shared API contract.
8. Test each major component before proceeding.
9. Do not claim functionality is complete without verification.
10. Identify technical limitations instead of implementing unreliable workarounds.
11. Keep the code maintainable, modular, and production-oriented.
12. Avoid introducing unnecessary dependencies.

## Required Development Workflow

Follow these phases in order:

**Phase 1 — Project Audit**
Inspect both platforms, identify the current state, and produce a complete implementation roadmap.

**Phase 2 — Architecture and Protocol**
Finalize application architecture, API contracts, communication formats, and security design.

**Phase 3 — Core Connectivity**
Complete mDNS, Android NSD, service resolution, and reliable Android-to-Mac connectivity.

**Phase 4 — Device Pairing**
Implement device identification, authorization, and trusted-device management.

**Phase 5 — File Transfer**
Implement and test bidirectional file transfer.

**Phase 6 — Clipboard Synchronization**
Implement clipboard synchronization within platform restrictions.

**Phase 7 — UI and Integration**
Complete both applications' interfaces and integrate all functionality.

**Phase 8 — Testing and Stabilization**
Perform integration testing, fix bugs, and validate the complete workflow.

**Phase 9 — Release Preparation**
Prepare production builds, signed APK, documentation, and GitHub release automation.

### Immediate Instruction

Start with **Phase 1 only**.

Inspect the existing repository and Android project thoroughly. Report:

- Existing architecture.
- Current implementation status.
- Missing functionality.
- Technical problems.
- Required dependencies.
- Proposed final architecture.
- Ordered implementation roadmap.

Do not begin implementing the entire application immediately. Wait for my approval of the audit and roadmap before proceeding to Phase 2.