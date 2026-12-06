import logging
import platform
import socket
from collections.abc import AsyncGenerator
from contextlib import asynccontextmanager

from fastapi import FastAPI, HTTPException

from mdns import MdnsAdvertiser

logger = logging.getLogger(__name__)


@asynccontextmanager
async def lifespan(_app: FastAPI) -> AsyncGenerator[None, None]:
    advertiser = MdnsAdvertiser(port=8000)
    try:
        await advertiser.start()
    except Exception:
        logger.exception("mDNS registration failed; aborting application startup")
        raise

    try:
        yield
    finally:
        await advertiser.close()


app = FastAPI(lifespan=lifespan)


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


@app.get("/api/device")
def get_device():
    return _get_device_information()