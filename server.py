import hashlib
import json
import logging
import os
import platform
import secrets
import socket
import sys
import uuid
from collections.abc import AsyncGenerator
from contextlib import asynccontextmanager
from datetime import datetime, timezone
from pathlib import Path
from typing import Annotated

from fastapi import Depends, FastAPI, File, Header, HTTPException, UploadFile
from fastapi.exceptions import RequestValidationError
from fastapi.responses import FileResponse, JSONResponse
from pydantic import BaseModel, Field
from starlette.requests import Request

from mdns import MdnsAdvertiser

logging.basicConfig(
    level=os.getenv("MACDROID_LOG_LEVEL", "INFO"),
    format="%(asctime)s %(levelname)s %(name)s %(message)s",
)
logger = logging.getLogger("macdroid")

PROTOCOL_VERSION = "1"
PORT = int(os.getenv("MACDROID_PORT", "8000"))
MAX_UPLOAD_BYTES = int(os.getenv("MACDROID_MAX_UPLOAD_MB", "2048")) * 1024 * 1024
DATA_DIR = Path(os.getenv("MACDROID_DATA_DIR", str(Path.home() / ".macdroid"))).expanduser()
UPLOAD_DIR = DATA_DIR / "uploads"
PAIRINGS_FILE = DATA_DIR / "paired_devices.json"


def utcnow() -> str:
    return datetime.now(timezone.utc).isoformat()


def safe_filename(filename: str) -> str:
    name = Path(filename.replace("\\", "/")).name.strip()
    if not name or name in {".", ".."}:
        raise HTTPException(status_code=400, detail="A valid filename is required")
    if "\x00" in name or len(name.encode("utf-8")) > 255:
        raise HTTPException(status_code=400, detail="Invalid filename")
    return name


def unique_destination(directory: Path, filename: str) -> Path:
    destination = directory / filename
    if not destination.exists():
        return destination
    stem = Path(filename).stem
    suffix = Path(filename).suffix
    index = 1
    while True:
        candidate = directory / f"{stem}-{index}{suffix}"
        if not candidate.exists():
            return candidate
        index += 1


def load_pairings() -> dict:
    if not PAIRINGS_FILE.exists():
        return {}
    try:
        return json.loads(PAIRINGS_FILE.read_text())
    except (json.JSONDecodeError, OSError):
        logger.exception("Unable to load paired devices")
        return {}


def save_pairings(pairings: dict) -> None:
    DATA_DIR.mkdir(parents=True, exist_ok=True)
    temporary = PAIRINGS_FILE.with_suffix(".tmp")
    temporary.write_text(json.dumps(pairings, indent=2))
    temporary.replace(PAIRINGS_FILE)


DATA_DIR.mkdir(parents=True, exist_ok=True)
UPLOAD_DIR.mkdir(parents=True, exist_ok=True)
paired_devices = load_pairings()
pending_pairings: dict[str, dict] = {}
transfers: dict[str, dict] = {}
clipboard_state: dict[str, object] = {
    "change_id": str(uuid.uuid4()),
    "content": "",
    "content_type": "text/plain",
    "origin_device_id": None,
    "updated_at": utcnow(),
}


@asynccontextmanager
async def lifespan(_app: FastAPI) -> AsyncGenerator[None, None]:
    advertiser = MdnsAdvertiser(port=PORT, protocol_version=PROTOCOL_VERSION)
    try:
        await advertiser.start()
    except Exception:
        logger.exception("mDNS registration failed; aborting application startup")
        raise

    try:
        yield
    finally:
        await advertiser.close()


app = FastAPI(
    title="MacDroid",
    version=PROTOCOL_VERSION,
    lifespan=lifespan,
)


class PairRequest(BaseModel):
    device_id: str = Field(min_length=8, max_length=128)
    device_name: str = Field(min_length=1, max_length=128)


class PairApproval(BaseModel):
    request_id: str = Field(min_length=1, max_length=128)


class ClipboardUpdate(BaseModel):
    change_id: str = Field(min_length=1, max_length=128)
    content: str = Field(max_length=1_000_000)
    content_type: str = Field(default="text/plain", max_length=128)
    origin_device_id: str | None = Field(default=None, max_length=128)


def token_hash(token: str) -> str:
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


def get_authenticated_device(
    authorization: Annotated[str | None, Header()] = None,
) -> dict:
    if not authorization or not authorization.lower().startswith("bearer "):
        raise HTTPException(
            status_code=401,
            detail="Missing bearer token",
            headers={"WWW-Authenticate": "Bearer"},
        )
    supplied_hash = token_hash(authorization.split(None, 1)[1].strip())
    for device_id, record in paired_devices.items():
        if record.get("token_hash") == supplied_hash:
            record["last_seen"] = utcnow()
            save_pairings(paired_devices)
            return {"device_id": device_id, **record}
    raise HTTPException(
        status_code=401,
        detail="Invalid or revoked token",
        headers={"WWW-Authenticate": "Bearer"},
    )


@app.exception_handler(HTTPException)
async def http_exception_handler(_request: Request, exc: HTTPException) -> JSONResponse:
    detail = exc.detail if isinstance(exc.detail, str) else str(exc.detail)
    return JSONResponse(
        status_code=exc.status_code,
        content={
            "error": {
                "code": exc.status_code,
                "message": detail,
                "path": str(_request.url.path),
                "timestamp": utcnow(),
            }
        },
        headers=exc.headers,
    )


@app.exception_handler(RequestValidationError)
async def validation_exception_handler(
    _request: Request,
    exc: RequestValidationError,
) -> JSONResponse:
    return JSONResponse(
        status_code=422,
        content={
            "error": {
                "code": "VALIDATION_ERROR",
                "message": "The request is invalid",
                "details": exc.errors(),
                "path": str(_request.url.path),
                "timestamp": utcnow(),
            }
        },
    )


def _get_device_information() -> dict[str, str]:
    try:
        hostname = socket.gethostname()
        operating_system = platform.platform()
    except OSError as exc:
        raise HTTPException(
            status_code=500,
            detail="Unable to retrieve device information",
        ) from exc

    return {
        "app_name": "MacDroid",
        "app_status": "online",
        "hostname": hostname,
        "operating_system": operating_system,
        "server_status": "online",
    }


@app.get("/")
def home():
    return {"message": "MacDroid connection successful!"}


@app.get("/health")
def health():
    return {"status": "ok", "protocol_version": PROTOCOL_VERSION}


@app.get("/api/device")
def get_device():
    return _get_device_information()


@app.get("/api/v1/device")
def get_device_v1():
    return {
        "protocol_version": PROTOCOL_VERSION,
        **_get_device_information(),
    }


@app.get("/api/status")
def get_status_legacy():
    return {
        "status": "online",
        "protocol_version": PROTOCOL_VERSION,
        "paired_device_count": len(paired_devices),
        "timestamp": utcnow(),
    }


@app.get("/api/capabilities")
def get_capabilities_legacy():
    return {
        "protocol_version": PROTOCOL_VERSION,
        "pairing": True,
        "file_upload": True,
        "file_download": True,
        "clipboard": True,
    }


@app.get("/api/v1/status")
def get_status(
    device: Annotated[dict, Depends(get_authenticated_device)],
):
    del device
    return {
        "status": "online",
        "protocol_version": PROTOCOL_VERSION,
        "paired_device_count": len(paired_devices),
        "active_transfers": sum(
            1 for transfer in transfers.values()
            if transfer["status"] in {"queued", "running", "paused"}
        ),
        "timestamp": utcnow(),
    }


@app.get("/api/v1/capabilities")
def get_capabilities(
    device: Annotated[dict, Depends(get_authenticated_device)],
):
    del device
    return {
        "protocol_version": PROTOCOL_VERSION,
        "pairing": True,
        "file_upload": True,
        "file_download": True,
        "file_delete": True,
        "clipboard": True,
        "transfer_limits": {
            "max_upload_bytes": MAX_UPLOAD_BYTES,
        },
    }


@app.post("/api/v1/pair/request", status_code=202)
def request_pairing(request: PairRequest):
    request_id = secrets.token_urlsafe(24)
    pending_pairings[request_id] = {
        "device_id": request.device_id,
        "device_name": request.device_name,
        "created_at": utcnow(),
    }
    logger.info("Pairing requested by device %s", request.device_id)
    return {
        "request_id": request_id,
        "status": "pending",
        "approval_required": True,
        "expires_in_seconds": 300,
    }


@app.post("/api/v1/pair/approve")
def approve_pairing(approval: PairApproval):
    pending = pending_pairings.pop(approval.request_id, None)
    if pending is None:
        raise HTTPException(status_code=404, detail="Pairing request not found")

    token = secrets.token_urlsafe(48)
    paired_devices[pending["device_id"]] = {
        "device_name": pending["device_name"],
        "token_hash": token_hash(token),
        "paired_at": utcnow(),
        "last_seen": None,
    }
    save_pairings(paired_devices)
    logger.info("Approved pairing for device %s", pending["device_id"])
    return {
        "status": "approved",
        "device_id": pending["device_id"],
        "token": token,
    }


@app.get("/api/v1/pair/pending")
def pending_pairings_endpoint():
    return [
        {
            "request_id": request_id,
            "device_id": record["device_id"],
            "device_name": record["device_name"],
            "created_at": record["created_at"],
        }
        for request_id, record in pending_pairings.items()
    ]


@app.post("/api/v1/pair/unpair")
def unpair_device(
    payload: dict,
    device: Annotated[dict, Depends(get_authenticated_device)],
):
    device_id = payload.get("device_id")
    if not device_id:
        raise HTTPException(status_code=400, detail="device_id is required")
    if device_id != device["device_id"]:
        raise HTTPException(status_code=403, detail="Cannot unpair another device")
    paired_devices.pop(device_id, None)
    save_pairings(paired_devices)
    logger.info("Unpaired device %s", device_id)
    return {"status": "unpaired", "device_id": device_id}


@app.get("/api/v1/pair/devices")
def list_paired_devices(
    device: Annotated[dict, Depends(get_authenticated_device)],
):
    del device
    return {
        "devices": [
            {
                "device_id": device_id,
                "device_name": record["device_name"],
                "paired_at": record["paired_at"],
                "last_seen": record["last_seen"],
            }
            for device_id, record in paired_devices.items()
        ]
    }


@app.get("/api/v1/files")
def list_files(
    device: Annotated[dict, Depends(get_authenticated_device)],
):
    del device
    files = []
    for path in sorted(UPLOAD_DIR.iterdir(), key=lambda item: item.name.lower()):
        if path.is_file():
            stat = path.stat()
            files.append(
                {
                    "name": path.name,
                    "size": stat.st_size,
                    "modified_at": datetime.fromtimestamp(
                        stat.st_mtime,
                        tz=timezone.utc,
                    ).isoformat(),
                }
            )
    return {"files": files}


@app.post("/api/v1/files/upload")
async def upload_file(
    file: Annotated[UploadFile, File()],
    device: Annotated[dict, Depends(get_authenticated_device)],
):
    if file.filename is None:
        raise HTTPException(status_code=400, detail="Filename is required")
    filename = safe_filename(file.filename)
    destination = unique_destination(UPLOAD_DIR, filename)
    transfer_id = str(uuid.uuid4())
    bytes_written = 0
    transfers[transfer_id] = {
        "transfer_id": transfer_id,
        "direction": "upload",
        "filename": destination.name,
        "size": 0,
        "status": "running",
        "started_at": utcnow(),
        "completed_at": None,
        "device_id": device["device_id"],
        "cancelled": False,
    }

    try:
        with destination.open("xb") as output:
            while chunk := await file.read(1024 * 1024):
                bytes_written += len(chunk)
                if bytes_written > MAX_UPLOAD_BYTES:
                    raise HTTPException(
                        status_code=413,
                        detail=f"Upload exceeds {MAX_UPLOAD_BYTES} byte limit",
                    )
                output.write(chunk)
                transfers[transfer_id]["size"] = bytes_written
        transfers[transfer_id].update(
            status="completed",
            completed_at=utcnow(),
        )
    except HTTPException:
        destination.unlink(missing_ok=True)
        transfers[transfer_id].update(status="failed", completed_at=utcnow())
        raise
    finally:
        await file.close()

    return {
        "transfer_id": transfer_id,
        "filename": destination.name,
        "size": bytes_written,
        "status": "completed",
    }


@app.get("/api/v1/files/download/{filename}")
def download_file(
    filename: str,
    device: Annotated[dict, Depends(get_authenticated_device)],
):
    del device
    filename = safe_filename(filename)
    path = (UPLOAD_DIR / filename).resolve()
    if UPLOAD_DIR.resolve() not in path.parents or not path.is_file():
        raise HTTPException(status_code=404, detail="File not found")
    transfer_id = str(uuid.uuid4())
    stat = path.stat()
    transfers[transfer_id] = {
        "transfer_id": transfer_id,
        "direction": "download",
        "filename": path.name,
        "size": stat.st_size,
        "status": "completed",
        "started_at": utcnow(),
        "completed_at": utcnow(),
    }
    return FileResponse(path, filename=path.name)


@app.delete("/api/v1/files/{filename}")
def delete_file(
    filename: str,
    device: Annotated[dict, Depends(get_authenticated_device)],
):
    del device
    filename = safe_filename(filename)
    path = (UPLOAD_DIR / filename).resolve()
    if UPLOAD_DIR.resolve() not in path.parents or not path.is_file():
        raise HTTPException(status_code=404, detail="File not found")
    path.unlink()
    return {"status": "deleted", "filename": filename}


@app.get("/api/v1/transfers")
def list_transfers(
    device: Annotated[dict, Depends(get_authenticated_device)],
):
    del device
    return {"transfers": list(reversed(list(transfers.values())))}


@app.post("/api/v1/transfers/{transfer_id}/cancel")
def cancel_transfer(
    transfer_id: str,
    device: Annotated[dict, Depends(get_authenticated_device)],
):
    del device
    transfer = transfers.get(transfer_id)
    if transfer is None:
        raise HTTPException(status_code=404, detail="Transfer not found")
    if transfer["status"] in {"completed", "failed"}:
        raise HTTPException(status_code=409, detail="Transfer cannot be cancelled")
    transfer["cancelled"] = True
    transfer["status"] = "cancelled"
    transfer["completed_at"] = utcnow()
    return transfer


@app.get("/api/v1/clipboard")
def get_clipboard(
    device: Annotated[dict, Depends(get_authenticated_device)],
):
    del device
    return dict(clipboard_state)


@app.put("/api/v1/clipboard")
def update_clipboard(
    update: ClipboardUpdate,
    device: Annotated[dict, Depends(get_authenticated_device)],
):
    if update.change_id == clipboard_state["change_id"]:
        return dict(clipboard_state)
    if update.content_type not in {"text/plain", "text/html"}:
        raise HTTPException(status_code=400, detail="Unsupported clipboard content type")
    clipboard_state.update(
        change_id=update.change_id,
        content=update.content,
        content_type=update.content_type,
        origin_device_id=device["device_id"],
        updated_at=utcnow(),
    )
    return dict(clipboard_state)