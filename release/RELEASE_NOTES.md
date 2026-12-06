# MacDroid 0.1.0

## Included

- macOS FastAPI backend with Zeroconf device advertising.
- Native Android NSD discovery and manual connection testing.
- Explicit pairing requests and bearer-token authentication.
- Authenticated file upload, listing, download, deletion, and transfer status APIs.
- Manual text clipboard synchronization.
- Android Storage Access Framework integration for file selection and download destinations.
- macOS launcher with virtual-environment setup and dependency installation.
- Backend automated tests and Android debug APK build support.

## Known limitations

- Local HTTP is cleartext and is not production TLS.
- Android clipboard synchronization is foreground/manual rather than a silent background service.
- Pairing approval is currently API-based; it does not include a complete native macOS approval window.
- Transfer pause/resume and a native macOS background transfer service are not implemented.
- No signed release APK is included until release keystore credentials are configured outside the repository.
