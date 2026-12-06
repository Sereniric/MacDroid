# Security

## Trust boundary and transport

MacDroid is restricted to a trusted local network. The backend binds to `0.0.0.0` by default and Android uses cleartext HTTP. HTTP does **not** encrypt requests, file contents, clipboard data, pairing secrets, or bearer tokens and does not authenticate the discovered Mac. Another participant on the network may intercept or modify traffic. Do not expose the backend to the public internet or use it for sensitive transfers on an untrusted network.

TLS and authenticated server identity are not implemented. Android's cleartext setting is enabled for local-network connectivity. Production use requires an authenticated encrypted transport and a trusted/pinned server identity.

## Host-controlled pairing

Android may create a pairing request but cannot approve it. The Mac host approves or rejects requests through a CLI that contacts loopback-only endpoints:

```bash
.venv/bin/python server.py pairing pending
.venv/bin/python server.py pairing approve REQUEST_ID
.venv/bin/python server.py pairing reject REQUEST_ID
```

The backend checks the actual socket peer address for loopback; it does not trust forwarded-IP headers. This prevents a remote Android client from invoking host approval, but any local process running on the Mac can call the loopback API. Requests use cryptographically random identifiers and a separate random polling secret; only the matching secret can read that request's status/token. Tokens are issued after host approval, acknowledgement removes the server's pending plaintext token, repeated approvals are rejected, and requests expire after five minutes. Expired/rejected status records are removed after a short retention window.

The polling secret and bearer token still traverse cleartext HTTP. The pairing workflow controls who may approve; it does not prevent network interception.

## Credentials at rest

The backend stores SHA-256 hashes of high-entropy bearer tokens, not the tokens themselves. Pairing metadata is written with owner-only permissions where supported.

Android encrypts bearer tokens and pending pairing poll secrets using AES-GCM. The AES key is generated in Android Keystore and is not exportable through application preferences. Existing plaintext `pair_token` values are migrated on first credential access: encrypted value persistence must succeed before the old preference is removed. If the Keystore key is missing/invalidated or stored ciphertext is corrupted, encrypted credentials are cleared and the device must pair again. Plaintext is never logged.

This protects persistent app preferences at rest; it does not protect credentials while the app is running or when transferred over HTTP.

## API authorization and file handling

- Pairing request creation and status polling are public only where required for an unpaired device; polling requires the separate per-request secret.
- Host list/approve/reject operations require a loopback connection.
- Device status/capability, file, transfer, clipboard, and paired-device APIs require bearer authentication.
- Transfer records and cancellation are scoped to the owning paired device.
- Upload size is bounded while reading request bodies and again while writing the file.
- Filenames are sanitized, control characters and oversized names are rejected, duplicate names do not overwrite existing files, and symlinks are excluded.
- Download/delete paths resolve beneath the configured upload directory.
- Validation errors omit submitted values. Bearer tokens and poll secrets are not logged.

Pairing approval is available through a local host CLI, not a macOS GUI. A local macOS process can invoke the loopback approval endpoint. The Android UI does not currently expose unpairing; the authenticated backend unpair API allows a device to revoke its own credential.
