# macOS setup

Requirements: macOS with Python 3.10 or newer.

```bash
python3 -m venv .venv
.venv/bin/pip install -r requirements.txt
.venv/bin/python -m uvicorn server:app --host 0.0.0.0 --port 8000
```

Alternative: double-click `macdroid-server.command`.

Configure with environment variables:

- `MACDROID_PORT` - HTTP and discovery port, default `8000`.
- `MACDROID_DATA_DIR` - data directory, default `~/.macdroid`.
- `MACDROID_MAX_UPLOAD_MB` - maximum upload size, default `2048`.
- `MACDROID_LOG_LEVEL` - logging level, default `INFO`.

Stop the server with Ctrl+C or close its launcher process. Zeroconf unregisters during FastAPI lifespan shutdown.

## Approve Android pairing requests

The backend must be running on the Mac. From the project root, list pending requests:

```bash
.venv/bin/python server.py pairing pending
```

Verify the device name and request ID on the Mac, then explicitly approve or reject:

```bash
.venv/bin/python server.py pairing approve REQUEST_ID
.venv/bin/python server.py pairing reject REQUEST_ID
```

Run exactly one decision command for a request. Approval is available only through the server's loopback-only host API; Android cannot approve its own request. The Android app must tap **Check pairing status** after approval. Requests expire after five minutes. Any local process on the Mac can call loopback, so keep the Mac account and running local processes trusted.

MacDroid uses cleartext HTTP. A trusted Wi-Fi network does not encrypt traffic; do not expose the server to the public internet or use an untrusted network for sensitive transfers.
