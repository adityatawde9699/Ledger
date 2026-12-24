"""Native Android sign-in: the session token travels in an Authorization header, not a cookie."""

import base64
import hashlib
import json
from datetime import UTC, datetime, timedelta

from fastapi.testclient import TestClient
from starlette.requests import Request as StarletteRequest

from app import auth
from app.config import settings
from app.models import AppSession
from app.rate_limit import _rate_limit_identity
from app.routers import auth as auth_router
from tests.conftest import TestSession, fastapi_app


def _google(monkeypatch):
    monkeypatch.setattr(settings, "auth_provider", "google")
    monkeypatch.setattr(auth_router, "_verify_token",
                        lambda _: auth.UserContext(id="test-user-1", email="test@ledger.local"))


def _fresh_credential() -> str:
    payload = base64.urlsafe_b64encode(json.dumps({"iat": int(datetime.now(UTC).timestamp())}).encode())
    return f"header.{payload.decode().rstrip('=')}.signature"


def test_native_session_works_without_cookie_or_origin(monkeypatch):
    _google(monkeypatch)
    original = fastapi_app.dependency_overrides.pop(auth.get_current_user)
    try:
        with TestClient(fastapi_app) as client:
            login = client.post("/auth/native/session", json={"credential": "x" * 20})
            assert login.status_code == 200, login.text
            assert "set-cookie" not in login.headers
            assert login.headers["cache-control"] == "no-store"
            body = login.json()
            assert body["user"]["id"] == "test-user-1"
            assert body["expires_in"] == auth.SESSION_HOURS * 3600
            bearer = {"Authorization": f"Bearer {body['token']}"}

            assert client.get("/profile", headers=bearer).status_code == 200
            # Writes need no Origin header when the session comes from the header.
            assert client.put("/profile", json={"display_name": "Phone"}, headers=bearer).status_code == 200

            with TestSession() as db:
                row = db.get(AppSession, hashlib.sha256(body["token"].encode()).hexdigest())
                row.reauthed_at = datetime.now(UTC) - timedelta(minutes=10)
                db.commit()
            assert client.get("/export/full", headers=bearer).status_code == 428
            assert client.post("/auth/reauth", json={"credential": _fresh_credential()},
                               headers=bearer).status_code == 200
            assert client.get("/export/full", headers=bearer).status_code == 200

            assert client.delete("/auth/session", headers=bearer).status_code == 200
            assert client.get("/profile", headers=bearer).status_code == 401
    finally:
        fastapi_app.dependency_overrides[auth.get_current_user] = original


def test_unknown_or_expired_bearer_session_is_rejected(monkeypatch):
    _google(monkeypatch)
    original = fastapi_app.dependency_overrides.pop(auth.get_current_user)
    try:
        with TestClient(fastapi_app) as client:
            assert client.get("/profile", headers={"Authorization": "Bearer not-a-session"}).status_code == 401
            token = client.post("/auth/native/session", json={"credential": "x" * 20}).json()["token"]
            with TestSession() as db:
                row = db.get(AppSession, hashlib.sha256(token.encode()).hexdigest())
                row.expires_at = datetime.now(UTC) - timedelta(seconds=1)
                db.commit()
            assert client.get("/profile", headers={"Authorization": f"Bearer {token}"}).status_code == 401
    finally:
        fastapi_app.dependency_overrides[auth.get_current_user] = original


def test_cookie_session_still_needs_origin_even_with_a_bearer_header(monkeypatch):
    """A browser request carries the cookie automatically; adding any Authorization header
    must not let it skip the Origin check."""
    _google(monkeypatch)
    original = fastapi_app.dependency_overrides.pop(auth.get_current_user)
    try:
        with TestClient(fastapi_app) as client:
            assert client.post("/auth/session", json={"credential": "x" * 20},
                               headers={"Origin": "http://localhost:5173"}).status_code == 200
            assert client.put("/profile", json={"display_name": "Blocked"},
                              headers={"Authorization": "Bearer anything"}).status_code == 403
            assert client.delete("/auth/session", headers={"Authorization": "Bearer anything"}).status_code == 403
    finally:
        fastapi_app.dependency_overrides[auth.get_current_user] = original


def test_native_sign_in_unavailable_outside_google_mode(monkeypatch):
    monkeypatch.setattr(settings, "auth_provider", "dev")
    with TestClient(fastapi_app) as client:
        assert client.post("/auth/native/session", json={"credential": "x" * 20}).status_code == 404


def test_rate_limit_identity_uses_the_bearer_session(monkeypatch):
    monkeypatch.setattr(settings, "auth_provider", "google")

    def request(ip: str, token: str) -> StarletteRequest:
        headers = [(b"authorization", f"Bearer {token}".encode())]
        return StarletteRequest({"type": "http", "method": "GET", "path": "/", "headers": headers, "client": (ip, 1)})

    assert _rate_limit_identity(request("10.0.0.1", "a")) == _rate_limit_identity(request("203.0.113.9", "a"))
    assert _rate_limit_identity(request("10.0.0.1", "a")) != _rate_limit_identity(request("10.0.0.1", "b"))
