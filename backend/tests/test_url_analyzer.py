"""Unit and API tests for SSRF-safe URL analysis and /analyze-url endpoint."""

from __future__ import annotations

import socket

import httpx
import pytest
from fastapi.testclient import TestClient

from app.main import create_app
from app.model import Wav2Vec2AasistDetector
from app.url_analyzer import UnsafeUrlError, inspect_url_safely, validate_public_url


def _public_resolver(host: str, port: int) -> list[tuple]:
    return [(socket.AF_INET, socket.SOCK_STREAM, 6, "", ("93.184.216.34", port))]


def _private_resolver(host: str, port: int) -> list[tuple]:
    return [(socket.AF_INET, socket.SOCK_STREAM, 6, "", ("10.0.0.12", port))]


@pytest.mark.parametrize(
    "blocked_url",
    [
        "http://127.0.0.1:8000/admin",
        "http://169.254.169.254/latest/meta-data/",
        "http://10.0.0.1/internal",
        "http://192.168.1.5/router",
        "http://localhost/secret",
        "file:///etc/passwd",
        "ftp://example.com/file",
    ],
)
def test_validate_public_url_blocks_ssrf_targets(blocked_url: str) -> None:
    with pytest.raises(UnsafeUrlError):
        validate_public_url(blocked_url, resolver=_public_resolver)


def test_validate_public_url_blocks_dns_rebinding_to_private_ip() -> None:
    with pytest.raises(UnsafeUrlError):
        validate_public_url("https://evil-rebind.example.com", resolver=_private_resolver)


def test_inspect_url_safely_expands_redirects_with_mock_transport() -> None:
    def handler(request: httpx.Request) -> httpx.Response:
        if str(request.url) == "https://bit.ly/demo":
            return httpx.Response(301, headers={"Location": "https://phish-example.xyz/kyc"})
        return httpx.Response(200)

    res = inspect_url_safely(
        "https://bit.ly/demo",
        resolver=_public_resolver,
        transport=httpx.MockTransport(handler),
    )
    assert res.redirect_count == 1
    assert res.expanded_url == "https://phish-example.xyz/kyc"
    assert res.risk_score > 0.05


def test_inspect_url_safely_blocks_redirect_into_loopback() -> None:
    def handler(request: httpx.Request) -> httpx.Response:
        return httpx.Response(302, headers={"Location": "http://127.0.0.1:8000/health"})

    with pytest.raises(UnsafeUrlError):
        inspect_url_safely(
            "https://bit.ly/ssrf",
            resolver=_public_resolver,
            transport=httpx.MockTransport(handler),
        )


def test_analyze_url_endpoint_rejects_ssrf_with_400() -> None:
    client = TestClient(create_app(Wav2Vec2AasistDetector(use_hf=False)))
    resp = client.post("/analyze-url", json={"url": "http://169.254.169.254/latest/meta-data"})
    assert resp.status_code == 400
