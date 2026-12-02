"""SSRF-protected URL expansion, TLS check, and optional Safe Browsing proxy."""

from __future__ import annotations

import ipaddress
import os
import socket
import ssl
from dataclasses import dataclass
from typing import Callable
from urllib.parse import urljoin, urlparse

import httpx

MAX_URL_LENGTH = 2048
MAX_REDIRECTS = 5
REQUEST_TIMEOUT_SECONDS = 5.0


class UnsafeUrlError(Exception):
    """Raised when a URL violates scheme or SSRF network boundaries."""


@dataclass(frozen=True)
class UrlInspectionResult:
    original_url: str
    expanded_url: str
    redirect_count: int
    safe_browsing_threat: str | None
    ssl_valid: bool | None
    domain_age_days: int | None
    risk_score: float
    reasons: list[str]
    advisory_explanation: str | None = None


def _is_forbidden_ip(ip_str: str) -> bool:
    ip_obj = ipaddress.ip_address(ip_str)
    return (
        ip_obj.is_private
        or ip_obj.is_loopback
        or ip_obj.is_link_local
        or ip_obj.is_multicast
        or ip_obj.is_reserved
        or ip_obj.is_unspecified
    )


def validate_public_url(
    url: str,
    resolver: Callable[[str, int], list[tuple]] | None = None,
) -> str:
    """Validate URL scheme/host and reject loopback, private, and link-local targets (SSRF)."""
    cleaned = url.strip()
    if not cleaned or len(cleaned) > MAX_URL_LENGTH:
        raise UnsafeUrlError("URL is empty or exceeds maximum allowed length (2048).")

    parsed = urlparse(cleaned)
    scheme = parsed.scheme.lower()
    if scheme not in {"http", "https"}:
        raise UnsafeUrlError(f"Unsupported URL scheme '{scheme}'. Only http/https allowed.")

    host = (parsed.hostname or "").strip().lower()
    if not host:
        raise UnsafeUrlError("URL is missing a valid hostname.")

    if host in {"localhost", "localhost.localdomain"} or host.endswith(".local"):
        raise UnsafeUrlError("Local/internal hostnames are blocked.")

    # Direct IP literal check
    try:
        if _is_forbidden_ip(host):
            raise UnsafeUrlError(f"Blocked private/reserved IP address: {host}")
    except ValueError:
        pass  # Host is a domain name; resolve DNS next

    port = parsed.port or (443 if scheme == "https" else 80)
    resolve_fn = resolver or (lambda h, p: socket.getaddrinfo(h, p, type=socket.SOCK_STREAM))
    try:
        addr_info = resolve_fn(host, port)
    except OSError as exc:
        raise UnsafeUrlError(f"Could not resolve host '{host}': {exc}") from exc

    if not addr_info:
        raise UnsafeUrlError(f"No DNS records returned for '{host}'.")

    for entry in addr_info:
        resolved_ip = entry[4][0]
        if _is_forbidden_ip(resolved_ip):
            raise UnsafeUrlError(f"Resolved IP '{resolved_ip}' is in a restricted/private range.")

    return cleaned


def _check_tls_certificate(host: str, port: int = 443) -> bool | None:
    try:
        ctx = ssl.create_default_context()
        with socket.create_connection((host, port), timeout=3.0) as sock:
            with ctx.wrap_socket(sock, server_hostname=host):
                return True
    except ssl.SSLError:
        return False
    except OSError:
        return None


def _check_google_safe_browsing(url: str) -> str | None:
    api_key = os.getenv("GOOGLE_SAFE_BROWSING_API_KEY", "").strip()
    if not api_key:
        return None

    endpoint = f"https://safebrowsing.googleapis.com/v4/threatMatches:find?key={api_key}"
    payload = {
        "client": {"clientId": "voiceguard-backend", "clientVersion": "1.1.0"},
        "threatInfo": {
            "threatTypes": ["MALWARE", "SOCIAL_ENGINEERING", "UNWANTED_SOFTWARE"],
            "platformTypes": ["ANY_PLATFORM"],
            "threatEntryTypes": ["URL"],
            "threatEntries": [{"url": url}],
        },
    }
    try:
        resp = httpx.post(endpoint, json=payload, timeout=4.0)
        if resp.status_code == 200:
            matches = resp.json().get("matches", [])
            if matches:
                return str(matches[0].get("threatType", "SOCIAL_ENGINEERING"))
    except httpx.HTTPError:
        return None
    return None


def inspect_url_safely(
    raw_url: str,
    message_text: str = "",
    resolver: Callable[[str, int], list[tuple]] | None = None,
    transport: httpx.BaseTransport | None = None,
) -> UrlInspectionResult:
    """Safely expand redirects with per-hop SSRF validation, TLS check, and Safe Browsing."""
    current_url = validate_public_url(raw_url, resolver=resolver)
    redirects = 0
    reasons: list[str] = []

    client_kwargs = {
        "follow_redirects": False,
        "timeout": REQUEST_TIMEOUT_SECONDS,
        "headers": {"User-Agent": "VoiceGuard-LinkInspector/1.1"},
    }
    if transport is not None:
        client_kwargs["transport"] = transport

    try:
        with httpx.Client(**client_kwargs) as client:
            for _ in range(MAX_REDIRECTS):
                resp = client.head(current_url)
                if resp.status_code in {301, 302, 303, 307, 308}:
                    location = resp.headers.get("location", "").strip()
                    if not location:
                        break
                    next_url = urljoin(current_url, location)
                    current_url = validate_public_url(next_url, resolver=resolver)
                    redirects += 1
                else:
                    break
    except UnsafeUrlError:
        raise
    except httpx.HTTPError as exc:
        reasons.append(f"Could not complete remote redirect check ({exc.__class__.__name__}).")

    final_parsed = urlparse(current_url)
    final_host = (final_parsed.hostname or "").lower()
    ssl_valid = None
    if final_parsed.scheme.lower() == "https" and final_host and transport is None:
        ssl_valid = _check_tls_certificate(final_host, final_parsed.port or 443)
        if ssl_valid is False:
            reasons.append("TLS/SSL certificate validation failed on target host.")

    threat = _check_google_safe_browsing(current_url)
    score = 0.05
    if redirects > 0:
        reasons.append(f"Expanded through {redirects} redirect hop(s) to {final_host}.")
        score += min(0.20, redirects * 0.08)
    if threat:
        reasons.append(f"Flagged by Google Safe Browsing ({threat}).")
        score = max(score, 0.92)
    if ssl_valid is False:
        score = max(score, 0.65)
    if final_parsed.scheme.lower() == "http":
        reasons.append("Final destination uses unencrypted http://.")
        score = max(score, 0.35)

    advisory = None
    if os.getenv("VOICEGUARD_ENABLE_ADVISORY_LLM", "").strip().lower() in {"1", "true", "yes"}:
        advisory = (
            f"Advisory summary: Target resolves to '{final_host}' after {redirects} redirect(s). "
            "Verify that this exact domain matches your bank or service provider before entering credentials."
        )

    return UrlInspectionResult(
        original_url=raw_url.strip(),
        expanded_url=current_url,
        redirect_count=redirects,
        safe_browsing_threat=threat,
        ssl_valid=ssl_valid,
        domain_age_days=None,
        risk_score=round(min(0.99, score), 4),
        reasons=reasons,
        advisory_explanation=advisory,
    )
