# Architecture

The macOS backend is FastAPI plus Uvicorn. Zeroconf advertises `_macdroid._tcp.local.` and includes protocol metadata in DNS-SD TXT records.

The Android application uses Android NSD discovery and `HttpURLConnection` for explicit HTTP requests. No web view or Android Python runtime is used. UI and network operations remain separated through discovery, HTTP client, and activity classes.

Data is stored locally under `~/.macdroid` by default: uploaded files in `uploads/` and paired-device metadata in `paired_devices.json`. Pairing tokens are stored only as SHA-256 hashes on the macOS backend.
