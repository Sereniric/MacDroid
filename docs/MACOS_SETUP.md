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
