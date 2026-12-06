# API

Protocol version: `1`

## Public endpoints

- `GET /` - legacy connectivity check.
- `GET /health` - server health.
- `GET /api/device` - legacy device information.
- `GET /api/status` - legacy status.
- `GET /api/capabilities` - legacy capabilities.
- `GET /api/v1/device` - versioned device information.
- `POST /api/v1/pair/request` - create a pairing request. Body: `{"device_id":"...","device_name":"..."}`.
- `POST /api/v1/pair/approve` - explicitly approve a pending request. Body: `{"request_id":"..."}`. Returns a one-time bearer token.
- `GET /api/v1/pair/pending` - list pending local pairing requests.

Protected endpoints require `Authorization: Bearer <token>`.

- `GET /api/v1/status`
- `GET /api/v1/capabilities`
- `GET /api/v1/pair/devices`
- `POST /api/v1/pair/unpair`
- `GET /api/v1/files`
- `POST /api/v1/files/upload` - multipart field `file`
- `GET /api/v1/files/download/{filename}`
- `DELETE /api/v1/files/{filename}`
- `GET /api/v1/transfers`
- `POST /api/v1/transfers/{transfer_id}/cancel`
- `GET /api/v1/clipboard`
- `PUT /api/v1/clipboard`

Clipboard update body: `{"change_id":"...","content":"...","content_type":"text/plain","origin_device_id":"..."}`.

Errors use: `{"error":{"code":...,"message":"...","path":"...","timestamp":"..."}}`.
