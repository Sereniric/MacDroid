import argparse
import hashlib
import ipaddress
import json
import logging
import os
import platform
import secrets
import socket
import sys
import tempfile
import time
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
from starlette.types import ASGIApp, Receive, Scope, Send
from urllib.error import HTTPError, URLError
from urllib.request import Request as UrlRequest, urlopen

from mdns import MdnsAdvertiser

logging.basicConfig(
    level=os.getenv("MACDROID_LOG_LEVEL", "INFO"),
    format="%(asctime)s %(levelname)s %(name)s %(message)s",
)
logger = logging.getLogger("macdroid")

PROTOCOL_VERSION = "1"
PORT = int(os.getenv("MACDROID_PORT", "8000"))
MAX_UPLOAD_BYTES = int(os.getenv("MACDROID_MAX_UPLOAD_MB", "2048")) * 1024 * 1024
MAX_MULTIPART_OVERHEAD_BYTES = 1024 * 1024
MAX_OTHER_REQUEST_BYTES = 5 * 1024 * 1024
PAIRING_REQUEST_TTL_SECONDS = 300
PAIRING_REQUEST_RETENTION_SECONDS = 300
MAX_PENDING_PAIRING_REQUESTS = 32
DATA_DIR = Path(os.getenv("MACDROID_DATA_DIR", str(Path.home() / ".macdroid"))).expanduser()
UPLOAD_DIR = DATA_DIR / "uploads"
PAIRINGS_FILE = DATA_DIR / "paired_devices.json"


def utcnow() -> str:
    return datetime.now(timezone.utc).isoformat()


def safe_filename(filename: str) -> str:
    name = Path(filename.replace("\\", "/")).name.strip()
    if not name or name in {".", ".."}:
        raise HTTPException(status_code=400, detail="A valid filename is required")
    if (
        any(ord(character) < 32 or ord(character) == 127 for character in name)
        or len(name.encode("utf-8")) > 255
    ):
        raise HTTPException(status_code=400, detail="Invalid filename")
    return name


def unique_destination(directory: Path, filename: str) -> Path:
    destination = directory / filename
    if not os.path.lexists(destination):
        return destination
    stem = Path(filename).stem
    suffix = Path(filename).suffix
    index = 1
    while True:
        candidate = directory / f"{stem}-{index}{suffix}"
        if not os.path.lexists(candidate):
            return candidate
        index += 1


def get_upload_path(filename: str) -> Path:
    filename = safe_filename(filename)
    root = UPLOAD_DIR.resolve()
    path = root / filename
    try:
        resolved = path.resolve(strict=True)
    except FileNotFoundError as exc:
        raise HTTPException(status_code=404, detail="File not found") from exc
    if path.is_symlink() or resolved.parent != root or not resolved.is_file():
        raise HTTPException(status_code=404, detail="File not found")
    return resolved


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
    descriptor, temporary_name = tempfile.mkstemp(
        prefix=".paired_devices.",
        suffix=".tmp",
        dir=DATA_DIR,
    )
    temporary = Path(temporary_name)
    try:
        with os.fdopen(descriptor, "w", encoding="utf-8") as output:
            output.write(json.dumps(pairings, indent=2))
            output.flush()
            os.fsync(output.fileno())
        os.replace(temporary, PAIRINGS_FILE)
        PAIRINGS_FILE.chmod(0o600)
    finally:
        temporary.unlink(missing_ok=True)


DATA_DIR.mkdir(mode=0o700, parents=True, exist_ok=True)
UPLOAD_DIR.mkdir(mode=0o700, parents=True, exist_ok=True)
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


def cleanup_pairing_requests(now: float | None = None) -> None:
    current_time = time.time() if now is None else now
    changed = False
    for request_id, record in list(pending_pairings.items()):
        expires_at = record["expires_at"]
        if record["status"] == "pending" and current_time >= expires_at:
            record.update(status="expired", issued_token=None, token_hash=None)
        elif (
            record["status"] == "approved"
            and current_time >= expires_at
            and not record["token_delivered"]
        ):
            paired = paired_devices.get(record["device_id"])
            if paired and paired.get("token_hash") == record.get("token_hash"):
                paired_devices.pop(record["device_id"], None)
                changed = True
            record.update(status="expired", issued_token=None, token_hash=None)
        if current_time >= expires_at + PAIRING_REQUEST_RETENTION_SECONDS:
            pending_pairings.pop(request_id, None)
    if changed:
        save_pairings(paired_devices)


def is_loopback_request(request: Request) -> bool:
    client = request.client
    if client is None:
        return False
    try:
        return ipaddress.ip_address(client.host).is_loopback
    except ValueError:
        return False


def require_local_host(request: Request) -> None:
    if not is_loopback_request(request):
        raise HTTPException(status_code=403, detail="Host-local approval is required")


class UploadRequestSizeLimit:
    def __init__(self, app: ASGIApp) -> None:
        self.app = app

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if scope["type"] != "http":
            await self.app(scope, receive, send)
            return

        is_upload = scope.get("path") == "/api/v1/files/upload"
        max_request_bytes = (
            MAX_UPLOAD_BYTES + MAX_MULTIPART_OVERHEAD_BYTES
            if is_upload
            else MAX_OTHER_REQUEST_BYTES
        )
        headers = dict(scope.get("headers", []))
        content_length = headers.get(b"content-length")
        if content_length is not None:
            try:
                declared_length = int(content_length)
            except ValueError:
                declared_length = max_request_bytes + 1
            if declared_length > max_request_bytes:
                response = JSONResponse(
                    status_code=413,
                    content={
                        "error": {
                            "code": 413,
                            "message": "Request body exceeds the configured size limit",
                            "path": scope["path"],
                            "timestamp": utcnow(),
                        }
                    },
                )
                await response(scope, receive, send)
                return

        received_bytes = 0

        async def limited_receive():
            nonlocal received_bytes
            message = await receive()
            if message["type"] == "http.request":
                received_bytes += len(message.get("body", b""))
                if received_bytes > max_request_bytes:
                    raise UploadBodyTooLarge
            return message

        try:
            await self.app(scope, limited_receive, send)
        except UploadBodyTooLarge:
            response = JSONResponse(
                status_code=413,
                content={
                    "error": {
                        "code": 413,
                        "message": "Request body exceeds the configured size limit",
                        "path": scope["path"],
                        "timestamp": utcnow(),
                    }
                },
            )
            await response(scope, receive, send)


class UploadBodyTooLarge(Exception):
    pass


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
app.add_middleware(UploadRequestSizeLimit)


class PairRequest(BaseModel):
    device_id: str = Field(min_length=8, max_length=128)
    device_name: str = Field(min_length=1, max_length=128)


class PairApproval(BaseModel):
    request_id: str = Field(min_length=1, max_length=128)


class PairingRequestId(BaseModel):
    request_id: str = Field(min_length=1, max_length=128)


class UnpairRequest(BaseModel):
    device_id: str = Field(min_length=1, max_length=128)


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
    parts = authorization.split(maxsplit=1) if authorization else []
    if len(parts) != 2 or parts[0].lower() != "bearer" or not parts[1].strip():
        raise HTTPException(
            status_code=401,
            detail="Missing bearer token",
            headers={"WWW-Authenticate": "Bearer"},
        )
    supplied_hash = token_hash(parts[1].strip())
    for device_id, record in paired_devices.items():
        if secrets.compare_digest(record.get("token_hash", ""), supplied_hash):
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
                "details": [
                    {
                        "location": error.get("loc"),
                        "message": error.get("msg"),
                        "type": error.get("type"),
                    }
                    for error in exc.errors()
                ],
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
    cleanup_pairing_requests()
    if sum(record["status"] == "pending" for record in pending_pairings.values()) >= MAX_PENDING_PAIRING_REQUESTS:
        raise HTTPException(status_code=429, detail="Too many pending pairing requests")

    request_id = secrets.token_urlsafe(32)
    poll_secret = secrets.token_urlsafe(32)
    expires_at = time.time() + PAIRING_REQUEST_TTL_SECONDS
    pending_pairings[request_id] = {
        "device_id": request.device_id,
        "device_name": request.device_name,
        "created_at": utcnow(),
        "expires_at": expires_at,
        "status": "pending",
        "poll_secret_hash": token_hash(poll_secret),
        "issued_token": None,
        "token_hash": None,
        "token_delivered": False,
    }
    logger.info("Pairing requested by device %s", request.device_id)
    return {
        "request_id": request_id,
        "poll_secret": poll_secret,
        "status": "pending",
        "approval_required": True,
        "expires_in_seconds": PAIRING_REQUEST_TTL_SECONDS,
    }


@app.post("/api/v1/pair/approve")
def approve_pairing(approval: PairApproval, request: Request):
    require_local_host(request)
    cleanup_pairing_requests()
    pending = pending_pairings.get(approval.request_id)
    if pending is None:
        raise HTTPException(status_code=404, detail="Pairing request not found")
    if pending["status"] != "pending":
        raise HTTPException(status_code=409, detail="Pairing request is no longer pending")

    token = secrets.token_urlsafe(48)
    hashed_token = token_hash(token)
    paired_devices[pending["device_id"]] = {
        "device_name": pending["device_name"],
        "token_hash": hashed_token,
        "paired_at": utcnow(),
        "last_seen": None,
    }
    save_pairings(paired_devices)
    pending.update(
        status="approved",
        issued_token=token,
        token_hash=hashed_token,
        approved_at=utcnow(),
    )
    logger.info("Approved pairing for device %s", pending["device_id"])
    return {
        "status": "approved",
        "device_id": pending["device_id"],
    }


@app.get("/api/v1/pair/pending")
def pending_pairings_endpoint(request: Request):
    require_local_host(request)
    cleanup_pairing_requests()
    return [
        {
            "request_id": request_id,
            "device_id": record["device_id"],
            "device_name": record["device_name"],
            "created_at": record["created_at"],
            "expires_at": datetime.fromtimestamp(
                record["expires_at"],
                tz=timezone.utc,
            ).isoformat(),
        }
        for request_id, record in pending_pairings.items()
        if record["status"] == "pending"
    ]


@app.post("/api/v1/pair/reject")
def reject_pairing(decision: PairingRequestId, request: Request):
    require_local_host(request)
    cleanup_pairing_requests()
    pending = pending_pairings.get(decision.request_id)
    if pending is None:
        raise HTTPException(status_code=404, detail="Pairing request not found")
    if pending["status"] != "pending":
        raise HTTPException(status_code=409, detail="Pairing request is no longer pending")
    pending.update(status="rejected", rejected_at=utcnow())
    return {"status": "rejected"}


@app.get("/api/v1/pair/status")
def pairing_status(
    request_id: str,
    pairing_secret: Annotated[str | None, Header(alias="X-Pairing-Secret")] = None,
):
    cleanup_pairing_requests()
    pending = pending_pairings.get(request_id)
    if (
        pending is None
        or not pairing_secret
        or not secrets.compare_digest(
            pending["poll_secret_hash"],
            token_hash(pairing_secret),
        )
    ):
        raise HTTPException(status_code=404, detail="Pairing request not found")

    response = {"request_id": request_id, "status": pending["status"]}
    if pending["status"] == "approved" and pending["issued_token"]:
        response["token"] = pending["issued_token"]
    return response


@app.post("/api/v1/pair/ack")
def acknowledge_pairing(
    decision: PairingRequestId,
    pairing_secret: Annotated[str | None, Header(alias="X-Pairing-Secret")] = None,
):
    cleanup_pairing_requests()
    pending = pending_pairings.get(decision.request_id)
    if (
        pending is None
        or not pairing_secret
        or not secrets.compare_digest(
            pending["poll_secret_hash"],
            token_hash(pairing_secret),
        )
    ):
        raise HTTPException(status_code=404, detail="Pairing request not found")
    if pending["status"] != "approved":
        raise HTTPException(status_code=409, detail="Pairing request is not approved")
    pending.update(issued_token=None, token_delivered=True)
    return {"status": "acknowledged"}


@app.post("/api/v1/pair/unpair")
def unpair_device(
    payload: UnpairRequest,
    device: Annotated[dict, Depends(get_authenticated_device)],
):
    device_id = payload.device_id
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
        if path.is_file() and not path.is_symlink():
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
        descriptor = os.open(
            destination,
            os.O_WRONLY | os.O_CREAT | os.O_EXCL | getattr(os, "O_NOFOLLOW", 0),
            0o600,
        )
        with os.fdopen(descriptor, "wb") as output:
            while chunk := await file.read(1024 * 1024):
                if transfers[transfer_id]["cancelled"]:
                    destination.unlink(missing_ok=True)
                    transfers[transfer_id].update(
                        status="cancelled",
                        completed_at=utcnow(),
                    )
                    return {
                        "transfer_id": transfer_id,
                        "filename": destination.name,
                        "size": bytes_written,
                        "status": "cancelled",
                    }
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
    path = get_upload_path(filename)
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
        "device_id": device["device_id"],
    }
    return FileResponse(path, filename=path.name)


@app.delete("/api/v1/files/{filename}")
def delete_file(
    filename: str,
    device: Annotated[dict, Depends(get_authenticated_device)],
):
    del device
    path = get_upload_path(filename)
    path.unlink()
    return {"status": "deleted", "filename": path.name}


@app.get("/api/v1/transfers")
def list_transfers(
    device: Annotated[dict, Depends(get_authenticated_device)],
):
    device_transfers = [
        transfer
        for transfer in transfers.values()
        if transfer.get("device_id") == device["device_id"]
    ]
    return {"transfers": list(reversed(device_transfers))}


@app.post("/api/v1/transfers/{transfer_id}/cancel")
def cancel_transfer(
    transfer_id: str,
    device: Annotated[dict, Depends(get_authenticated_device)],
):
    transfer = transfers.get(transfer_id)
    if transfer is None:
        raise HTTPException(status_code=404, detail="Transfer not found")
    if transfer.get("device_id") != device["device_id"]:
        raise HTTPException(status_code=404, detail="Transfer not found")
    if transfer["status"] not in {"queued", "running", "paused"}:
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


def _call_local_pairing_api(path: str, payload: dict | None = None) -> dict | list:
    data = None if payload is None else json.dumps(payload).encode("utf-8")
    request = UrlRequest(
        f"http://127.0.0.1:{PORT}{path}",
        data=data,
        headers={"Content-Type": "application/json"} if data is not None else {},
        method="GET" if data is None else "POST",
    )
    try:
        with urlopen(request, timeout=5) as response:
            return json.loads(response.read())
    except HTTPError as exc:
        try:
            response_body = json.loads(exc.read())
            message = response_body.get("error", {}).get("message", "Request failed")
        except (json.JSONDecodeError, AttributeError):
            message = "Request failed"
        raise RuntimeError(f"Local pairing command failed: {message}") from exc
    except URLError as exc:
        raise RuntimeError(
            f"MacDroid is not reachable at 127.0.0.1:{PORT}; start the backend first"
        ) from exc


def pairing_cli(arguments: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Host-local MacDroid pairing approval")
    commands = parser.add_subparsers(dest="command", required=True)
    pairing_parser = commands.add_parser("pairing", help="Manage Android pairing requests")
    subparsers = pairing_parser.add_subparsers(dest="action", required=True)
    subparsers.add_parser("pending", help="List pairing requests awaiting host approval")
    approve_parser = subparsers.add_parser("approve", help="Approve a pairing request")
    approve_parser.add_argument("request_id")
    reject_parser = subparsers.add_parser("reject", help="Reject a pairing request")
    reject_parser.add_argument("request_id")
    options = parser.parse_args(arguments)

    try:
        if options.action == "pending":
            result = _call_local_pairing_api("/api/v1/pair/pending")
            if not result:
                print("No pending pairing requests.")
                return 0
            for record in result:
                print(
                    f"Request: {record['request_id']}\n"
                    f"Device: {record['device_name']} ({record['device_id']})\n"
                    f"Created: {record['created_at']}\n"
                    f"Expires: {record['expires_at']}\n"
                )
            return 0

        route = "approve" if options.action == "approve" else "reject"
        result = _call_local_pairing_api(
            f"/api/v1/pair/{route}",
            {"request_id": options.request_id},
        )
        outcome = "approved" if options.action == "approve" else "rejected"
        print(f"Pairing request was {outcome}.")
        if options.action == "approve":
            print("The Android device must check pairing status to receive its token.")
        return 0
    except RuntimeError as exc:
        print(str(exc), file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(pairing_cli(sys.argv[1:]))