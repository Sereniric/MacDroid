import io
import time

import pytest
from fastapi.testclient import TestClient

import server


@pytest.fixture(autouse=True)
def isolate_server_state(tmp_path, monkeypatch):
    data_dir = tmp_path / "macdroid"
    upload_dir = data_dir / "uploads"
    upload_dir.mkdir(parents=True)
    monkeypatch.setattr(server, "DATA_DIR", data_dir)
    monkeypatch.setattr(server, "UPLOAD_DIR", upload_dir)
    monkeypatch.setattr(server, "PAIRINGS_FILE", data_dir / "paired_devices.json")
    server.pending_pairings.clear()
    server.paired_devices.clear()
    server.transfers.clear()
    server.clipboard_state.update(
        change_id="test-initial",
        content="",
        content_type="text/plain",
        origin_device_id=None,
        updated_at=server.utcnow(),
    )
    yield
    server.pending_pairings.clear()
    server.paired_devices.clear()
    server.transfers.clear()


def host_client() -> TestClient:
    return TestClient(server.app, client=("127.0.0.1", 9000))


def remote_client() -> TestClient:
    return TestClient(server.app, client=("192.168.1.50", 9000))


def request_pairing(client: TestClient, device_id: str = "android-test-device-1") -> dict:
    response = client.post(
        "/api/v1/pair/request",
        json={"device_id": device_id, "device_name": "Test Android"},
    )
    assert response.status_code == 202
    result = response.json()
    assert len(result["request_id"]) >= 40
    assert len(result["poll_secret"]) >= 40
    return result


def approve_from_host(client: TestClient, request_id: str) -> None:
    response = client.post(
        "/api/v1/pair/approve",
        json={"request_id": request_id},
    )
    assert response.status_code == 200
    assert "token" not in response.json()


def retrieve_pairing_token(client: TestClient, request: dict) -> str:
    response = client.get(
        "/api/v1/pair/status",
        params={"request_id": request["request_id"]},
        headers={"X-Pairing-Secret": request["poll_secret"]},
    )
    assert response.status_code == 200
    assert response.json()["status"] == "approved"
    return response.json()["token"]


def paired_headers(client: TestClient, device_id: str = "android-test-device-1") -> dict[str, str]:
    request = request_pairing(client, device_id)
    approve_from_host(client, request["request_id"])
    token = retrieve_pairing_token(client, request)
    acknowledged = client.post(
        "/api/v1/pair/ack",
        json={"request_id": request["request_id"]},
        headers={"X-Pairing-Secret": request["poll_secret"]},
    )
    assert acknowledged.status_code == 200
    return {"Authorization": f"Bearer {token}"}


def test_pairing_requires_host_approval_and_binds_token_delivery():
    with remote_client() as remote:
        request = request_pairing(remote)
        assert remote.post(
            "/api/v1/pair/approve",
            json={"request_id": request["request_id"]},
        ).status_code == 403
        assert remote.get("/api/v1/pair/pending").status_code == 403
        assert remote.get(
            "/api/v1/pair/status",
            params={"request_id": request["request_id"]},
            headers={"X-Pairing-Secret": "wrong-secret"},
        ).status_code == 404

        pending = remote.get(
            "/api/v1/pair/status",
            params={"request_id": request["request_id"]},
            headers={"X-Pairing-Secret": request["poll_secret"]},
        )
        assert pending.status_code == 200
        assert pending.json() == {
            "request_id": request["request_id"],
            "status": "pending",
        }

    with host_client() as host:
        host_pending = host.get("/api/v1/pair/pending")
        assert host_pending.status_code == 200
        assert host_pending.json()[0]["request_id"] == request["request_id"]
        approve_from_host(host, request["request_id"])
        repeated_approval = host.post(
            "/api/v1/pair/approve",
            json={"request_id": request["request_id"]},
        )
        assert repeated_approval.status_code == 409

    with remote_client() as remote:
        token = retrieve_pairing_token(remote, request)
        assert remote.get(
            "/api/v1/pair/status",
            params={"request_id": request["request_id"]},
            headers={"X-Pairing-Secret": request["poll_secret"]},
        ).json().get("token") == token
        assert remote.post(
            "/api/v1/pair/ack",
            json={"request_id": request["request_id"]},
            headers={"X-Pairing-Secret": request["poll_secret"]},
        ).status_code == 200
        assert "token" not in remote.get(
            "/api/v1/pair/status",
            params={"request_id": request["request_id"]},
            headers={"X-Pairing-Secret": request["poll_secret"]},
        ).json()

        protected = remote.get(
            "/api/v1/status",
            headers={"Authorization": f"Bearer {token}"},
        )
        assert protected.status_code == 200


def test_pairing_expiration_and_rejection(monkeypatch):
    clock = [1_000.0]
    monkeypatch.setattr(server.time, "time", lambda: clock[0])
    with remote_client() as remote:
        expired_request = request_pairing(remote, "android-expiring-device")
        clock[0] += server.PAIRING_REQUEST_TTL_SECONDS + 1
        expired = remote.get(
            "/api/v1/pair/status",
            params={"request_id": expired_request["request_id"]},
            headers={"X-Pairing-Secret": expired_request["poll_secret"]},
        )
        assert expired.status_code == 200
        assert expired.json()["status"] == "expired"
        clock[0] += server.PAIRING_REQUEST_RETENTION_SECONDS + 1
        assert remote.get(
            "/api/v1/pair/status",
            params={"request_id": expired_request["request_id"]},
            headers={"X-Pairing-Secret": expired_request["poll_secret"]},
        ).status_code == 404

        rejected_request = request_pairing(remote, "android-rejected-device")
        with host_client() as host:
            response = host.post(
                "/api/v1/pair/reject",
                json={"request_id": rejected_request["request_id"]},
            )
            assert response.status_code == 200
        rejected = remote.get(
            "/api/v1/pair/status",
            params={"request_id": rejected_request["request_id"]},
            headers={"X-Pairing-Secret": rejected_request["poll_secret"]},
        )
        assert rejected.json()["status"] == "rejected"


def test_pairing_invalid_ack_and_independent_tokens():
    with remote_client() as client:
        first = request_pairing(client, "android-one-device")
        with host_client() as host:
            approve_from_host(host, first["request_id"])
            assert host.post(
                "/api/v1/pair/approve",
                json={"request_id": "not-a-valid-request"},
            ).status_code == 404
        first_token = retrieve_pairing_token(client, first)

        second = request_pairing(client, "android-two-device")
        with host_client() as host:
            approve_from_host(host, second["request_id"])
        second_token = retrieve_pairing_token(client, second)
        assert first_token != second_token
        assert client.post(
            "/api/v1/pair/ack",
            json={"request_id": first["request_id"]},
            headers={"X-Pairing-Secret": "not-the-poll-secret"},
        ).status_code == 404


def test_device_status_and_authentication():
    with host_client() as client:
        assert client.get("/api/device").status_code == 200
        assert client.get("/api/v1/device").status_code == 200
        assert client.get("/api/status").status_code == 200
        assert client.get("/api/v1/status").status_code == 401
        assert client.get(
            "/api/v1/status",
            headers={"Authorization": "Bearer "},
        ).status_code == 401
        headers = paired_headers(client)
        status = client.get("/api/v1/status", headers=headers)
        assert status.status_code == 200
        assert status.json()["status"] == "online"


def test_file_auth_path_traversal_and_invalid_filename():
    with host_client() as client:
        assert client.get("/api/v1/files").status_code == 401
        assert client.get("/api/v1/clipboard").status_code == 401
        assert client.get("/api/v1/transfers").status_code == 401
        assert client.delete("/api/v1/files/anything.txt").status_code == 401
        headers = paired_headers(client)

        upload = client.post(
            "/api/v1/files/upload",
            headers=headers,
            files={"file": ("../../escaped.txt", io.BytesIO(b"safe"), "text/plain")},
        )
        assert upload.status_code == 200
        assert upload.json()["filename"] == "escaped.txt"
        assert (server.UPLOAD_DIR / "escaped.txt").read_bytes() == b"safe"
        assert not (server.DATA_DIR / "escaped.txt").exists()

        with pytest.raises(server.HTTPException) as invalid_filename:
            server.safe_filename("bad\nname.txt")
        assert invalid_filename.value.status_code == 400

        outside = server.DATA_DIR / "outside.txt"
        outside.write_text("not for download")
        (server.UPLOAD_DIR / "link.txt").symlink_to(outside)
        assert client.get("/api/v1/files/download/link.txt", headers=headers).status_code == 404
        assert client.delete("/api/v1/files/link.txt", headers=headers).status_code == 404
        assert all(item["name"] != "link.txt" for item in client.get(
            "/api/v1/files",
            headers=headers,
        ).json()["files"])


def test_upload_request_size_limit(monkeypatch):
    monkeypatch.setattr(server, "MAX_UPLOAD_BYTES", 1)
    monkeypatch.setattr(server, "MAX_MULTIPART_OVERHEAD_BYTES", 0)
    with host_client() as client:
        headers = paired_headers(client)
        response = client.post(
            "/api/v1/files/upload",
            headers=headers,
            files={"file": ("large.txt", io.BytesIO(b"too large"), "text/plain")},
        )
        assert response.status_code == 413


def test_transfer_history_is_scoped_to_owning_device():
    with host_client() as client:
        first_headers = paired_headers(client, "android-transfer-owner")
        uploaded = client.post(
            "/api/v1/files/upload",
            headers=first_headers,
            files={"file": ("transfer.txt", io.BytesIO(b"data"), "text/plain")},
        )
        transfer_id = uploaded.json()["transfer_id"]

        other_headers = paired_headers(client, "android-other-owner")
        other_list = client.get("/api/v1/transfers", headers=other_headers)
        assert all(item["transfer_id"] != transfer_id for item in other_list.json()["transfers"])
        assert client.post(
            f"/api/v1/transfers/{transfer_id}/cancel",
            headers=other_headers,
        ).status_code == 404


def test_clipboard_requires_auth_and_rejects_invalid_content_type():
    with host_client() as client:
        assert client.get("/api/v1/clipboard").status_code == 401
        headers = paired_headers(client)
        bad = client.put(
            "/api/v1/clipboard",
            headers=headers,
            json={
                "change_id": "bad-type",
                "content": "payload",
                "content_type": "application/octet-stream",
            },
        )
        assert bad.status_code == 400
        update = client.put(
            "/api/v1/clipboard",
            headers=headers,
            json={
                "change_id": "change-1",
                "content": "copied text",
                "content_type": "text/plain",
                "origin_device_id": "android-test-device-1",
            },
        )
        assert update.status_code == 200
        duplicate = client.put(
            "/api/v1/clipboard",
            headers=headers,
            json={
                "change_id": "change-1",
                "content": "copied text",
                "content_type": "text/plain",
                "origin_device_id": "android-test-device-1",
            },
        )
        assert duplicate.json()["change_id"] == "change-1"
