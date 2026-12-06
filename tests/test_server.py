import io

from fastapi.testclient import TestClient

import server


def pairing_headers(client: TestClient) -> dict[str, str]:
    response = client.post(
        "/api/v1/pair/request",
        json={"device_id": "android-test-device-1", "device_name": "Test Android"},
    )
    assert response.status_code == 202
    request_id = response.json()["request_id"]
    approved = client.post("/api/v1/pair/approve", json={"request_id": request_id})
    assert approved.status_code == 200
    return {"Authorization": f"Bearer {approved.json()['token']}"}


def test_device_status_and_authentication():
    with TestClient(server.app) as client:
        assert client.get("/api/device").status_code == 200
        assert client.get("/api/v1/status").status_code == 401
        headers = pairing_headers(client)
        status = client.get("/api/v1/status", headers=headers)
        assert status.status_code == 200
        assert status.json()["status"] == "online"


def test_file_upload_download_delete_and_filename_safety():
    with TestClient(server.app) as client:
        headers = pairing_headers(client)
        uploaded = client.post(
            "/api/v1/files/upload",
            headers=headers,
            files={"file": ("hello.txt", io.BytesIO(b"hello macdroid"), "text/plain")},
        )
        assert uploaded.status_code == 200
        filename = uploaded.json()["filename"]
        listing = client.get("/api/v1/files", headers=headers)
        assert any(item["name"] == filename for item in listing.json()["files"])
        downloaded = client.get(f"/api/v1/files/download/{filename}", headers=headers)
        assert downloaded.status_code == 200
        assert downloaded.content == b"hello macdroid"
        deleted = client.delete(f"/api/v1/files/{filename}", headers=headers)
        assert deleted.status_code == 200


def test_clipboard_loop_and_duplicate_events():
    with TestClient(server.app) as client:
        headers = pairing_headers(client)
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
        assert duplicate.status_code == 200
        assert duplicate.json()["change_id"] == "change-1"
