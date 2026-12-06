# Architecture

The macOS backend is FastAPI plus Uvicorn. Zeroconf advertises `_macdroid._tcp.local.` and includes protocol metadata in DNS-SD TXT records. Android uses native NSD discovery and `HttpURLConnection`; network calls run on a background executor.

## Pairing flow

1. Android sends a device ID/name to `POST /api/v1/pair/request`.
2. The backend creates an unpredictable request ID and a separate polling secret, stores only a hash of the polling secret, and expires the request after five minutes.
3. The Mac host runs `python server.py pairing pending`, then `python server.py pairing approve REQUEST_ID` or `reject REQUEST_ID`.
4. The approval/rejection endpoints check the socket peer is loopback. Android cannot call them remotely.
5. Android polls `GET /api/v1/pair/status` with the request ID and `X-Pairing-Secret`. Only the matching request secret can observe status or receive the approved bearer token.
6. Android encrypts the token and polling secret using AES-GCM with an Android Keystore key, then acknowledges delivery. The backend stores only a hash of the bearer token and discards its pending plaintext copy after acknowledgement.

The host CLI uses loopback HTTP. This is a local-process boundary, not OS-user authentication: any local Mac process can call the host endpoints. Android polling remains over cleartext HTTP and is subject to interception on the network.

## Data and authorization

By default, the backend stores files under `~/.macdroid/uploads` and paired-device hashes in `~/.macdroid/paired_devices.json`. File paths are resolved beneath the upload root; symlink files are not listed, downloaded, or deleted. Upload bodies are streamed and size-limited.

Protected API calls authenticate bearer tokens by comparing their SHA-256 hashes with paired-device records. Transfer status/cancellation are scoped to the device that owns a transfer. Clipboard state is shared among paired devices.

## Android credentials

`MacDroidCredentialStore` keeps encrypted values in app preferences and the AES key in Android Keystore. It migrates the former plaintext `pair_token` preference on first access, removing it only after encrypted persistence succeeds. If the key is lost/invalidated or ciphertext cannot be authenticated, credentials are cleared and pairing is required again.

## Transport limitation

The current backend and Android client use cleartext HTTP. There is no TLS, certificate validation, or authenticated encryption. Use only on a trusted local network; the current protocol must not be described as secure against network interception.
