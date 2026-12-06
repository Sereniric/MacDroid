# API

Protocol version: `1`. All endpoints use local-network HTTP; transport traffic is not encrypted. Do not expose the service to untrusted networks.

## Public discovery and health

- `GET /` - legacy connection response.
- `GET /health` - health and protocol version.
- `GET /api/device` - legacy device information.
- `GET /api/v1/device` - versioned device information used by Android discovery.
- `GET /api/status` - legacy status without paired-device counts.
- `GET /api/capabilities` - legacy capabilities.

The legacy and discovery endpoints are intentionally public so an unpaired Android device can discover and identify the Mac. `GET /api/v1/status` and `GET /api/v1/capabilities` require bearer authentication.

## Pairing

### Request pairing from Android

`POST /api/v1/pair/request` is unauthenticated because the Android device is not paired yet. Request body:

```json
{"device_id":"android-install-id","device_name":"Android device"}
```

Returns an unguessable `request_id`, a separate random `poll_secret`, status `pending`, and a 300-second expiry. The server stores only a hash of the poll secret. Pending requests are capped and expire; expired/rejected status records are retained briefly so the requesting device can observe their final state.

### Host-only operations

The following APIs reject requests not received over a loopback connection:

- `GET /api/v1/pair/pending` - list pending requests.
- `POST /api/v1/pair/approve` - body `{"request_id":"..."}`; transitions once to approved and does **not** return a bearer token.
- `POST /api/v1/pair/reject` - body `{"request_id":"..."}`; transitions once to rejected.

Use the Mac-side CLI from the project root while the backend is running:

```bash
.venv/bin/python server.py pairing pending
.venv/bin/python server.py pairing approve REQUEST_ID
.venv/bin/python server.py pairing reject REQUEST_ID
```

The CLI calls loopback-only host endpoints. Android cannot approve its own request.

### Android status and token retrieval

- `GET /api/v1/pair/status?request_id=...`
- `POST /api/v1/pair/ack` with body `{"request_id":"..."}`

Both require `X-Pairing-Secret: <poll_secret>`. Status is one of `pending`, `approved`, `expired`, or `rejected`. After approval, the token is returned only to a caller presenting the matching request ID and poll secret. The Android app persists the token encrypted, then acknowledges delivery; after acknowledgement the server no longer returns the plaintext token. Repeated host approval is rejected.

An unguessable request ID is not a substitute for transport security: with HTTP, a network observer can intercept the poll secret or bearer token.

## Authenticated endpoints

Protected API calls require `Authorization: Bearer <token>`. The Mac stores a hash of each token.

- `GET /api/v1/status`
- `GET /api/v1/capabilities`
- `GET /api/v1/pair/devices`
- `POST /api/v1/pair/unpair` - body `{"device_id":"..."}`; a device can revoke only its own pairing.
- `GET /api/v1/files`
- `POST /api/v1/files/upload` - multipart field `file`; streams file content and enforces the configured maximum file size plus bounded multipart overhead.
- `GET /api/v1/files/download/{filename}`
- `DELETE /api/v1/files/{filename}`
- `GET /api/v1/transfers` - only the authenticated device's transfer records.
- `POST /api/v1/transfers/{transfer_id}/cancel` - only the transfer owner.
- `GET /api/v1/clipboard`
- `PUT /api/v1/clipboard`

Clipboard body:

```json
{"change_id":"...","content":"...","content_type":"text/plain","origin_device_id":"..."}
```

Only `text/plain` and `text/html` are accepted; content is limited to 1,000,000 characters.

## Responses and validation

Errors use a structured envelope:

```json
{"error":{"code":400,"message":"...","path":"/api/v1/...","timestamp":"..."}}
```

Validation errors return field locations and safe validation messages without echoing submitted values. File names are reduced to a basename, control characters and oversized names are rejected, symlink entries are not served, and resolved file paths must remain direct children of the upload directory. Upload bodies are bounded while being received, including requests without `Content-Length`.
