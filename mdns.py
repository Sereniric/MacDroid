import ipaddress
import logging
import socket

from zeroconf import ServiceInfo
from zeroconf.asyncio import AsyncZeroconf

logger = logging.getLogger(__name__)


def _get_local_ip_addresses() -> list[str]:
    addresses = {
        result[4][0]
        for result in socket.getaddrinfo(
            socket.gethostname(), None, socket.AF_INET, socket.SOCK_STREAM
        )
    }
    local_addresses = []
    for address in addresses:
        parsed_address = ipaddress.ip_address(address)
        if (
            parsed_address.is_loopback
            or parsed_address.is_link_local
            or parsed_address.is_unspecified
            or parsed_address.is_multicast
        ):
            continue
        local_addresses.append(address)
    local_addresses.sort()
    if not local_addresses:
        raise OSError("No usable local IPv4 address found for mDNS")
    return local_addresses


def _get_service_hostname() -> str:
    hostname_label = socket.gethostname().rstrip(".").split(".", 1)[0]
    hostname_label = "".join(
        character
        if character.isascii() and (character.isalnum() or character == "-")
        else "-"
        for character in hostname_label
    ).strip("-")
    hostname_label = hostname_label[:63].rstrip("-") or "macdroid"
    return f"{hostname_label.lower()}.local."


class MdnsAdvertiser:
    def __init__(self, port: int = 8000, protocol_version: str = "1") -> None:
        self._port = port
        self._protocol_version = protocol_version
        self._zeroconf: AsyncZeroconf | None = None
        self._service_info: ServiceInfo | None = None
        self._registered = False

    async def start(self) -> None:
        if self._zeroconf is not None:
            raise RuntimeError("The MacDroid mDNS advertiser is already started")

        local_addresses = _get_local_ip_addresses()
        hostname = _get_service_hostname()
        instance_suffix = hostname.removesuffix(".local.")[:54].rstrip("-")
        instance_name = f"MacDroid-{instance_suffix or 'macdroid'}"
        service_info = ServiceInfo(
            "_macdroid._tcp.local.",
            f"{instance_name}._macdroid._tcp.local.",
            addresses=[socket.inet_aton(address) for address in local_addresses],
            port=self._port,
            server=hostname,
            properties={
                b"protocol": b"macdroid",
                b"protocol_version": self._protocol_version.encode("ascii"),
                b"app": b"MacDroid",
            },
        )
        zeroconf = AsyncZeroconf(interfaces=local_addresses)
        self._zeroconf = zeroconf
        self._service_info = service_info

        try:
            await zeroconf.async_register_service(
                service_info, allow_name_change=True
            )
        except BaseException:
            await self.close()
            raise

        self._registered = True
        logger.info(
            "Registered mDNS service %s at %s:%d",
            service_info.name,
            ", ".join(local_addresses),
            self._port,
        )

    async def close(self) -> None:
        zeroconf = self._zeroconf
        service_info = self._service_info
        registered = self._registered
        self._zeroconf = None
        self._service_info = None
        self._registered = False

        if zeroconf is None:
            return

        try:
            if registered and service_info is not None:
                try:
                    await zeroconf.async_unregister_service(service_info)
                except Exception:
                    logger.exception("Failed to unregister the MacDroid mDNS service")
        finally:
            try:
                await zeroconf.async_close()
            except Exception:
                logger.exception("Failed to close the Zeroconf instance")
