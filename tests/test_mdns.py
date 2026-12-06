import socket

import mdns


def test_service_hostname_is_valid_dns_label():
    hostname = mdns._get_service_hostname()
    assert hostname.endswith(".local.")
    assert len(hostname) <= 69
    assert all(
        character.isascii() and (character.isalnum() or character in ".-")
        for character in hostname
    )


def test_local_ip_addresses_are_usable_ipv4(monkeypatch):
    monkeypatch.setattr(
        mdns.socket,
        "getaddrinfo",
        lambda *_args, **_kwargs: [
            (socket.AF_INET, socket.SOCK_STREAM, 6, "", ("192.168.1.24", 0)),
            (socket.AF_INET, socket.SOCK_STREAM, 6, "", ("127.0.0.1", 0)),
        ],
    )
    assert mdns._get_local_ip_addresses() == ["192.168.1.24"]
