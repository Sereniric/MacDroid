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

- Local HTTP is cleartext; TLS is not configured.
- Pairing approval is API-based and does not require an independent Mac-side approval prompt.
- Android clipboard synchronization is manual and foreground-only.
- Transfer pause/resume and a native macOS background transfer service are not implemented.
- Android UI does not expose paired-device unpairing or transfer history.
- Use only on a trusted local network; do not expose the backend to the public internet.
