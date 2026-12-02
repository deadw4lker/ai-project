"""Tests for salted SHA-256 caller reputation lookup (/check-caller-hash)."""

from __future__ import annotations

import hashlib

from fastapi.testclient import TestClient

from app.main import create_app
from app.model import Wav2Vec2AasistDetector
from app.reputation import CallerReputationStore


def test_check_caller_hash_returns_reported_and_unreported() -> None:
    sample_hash = hashlib.sha256(b"salt:+919111222333").hexdigest()
    other_hash = hashlib.sha256(b"salt:+919999999999").hexdigest()

    store = CallerReputationStore(initial_hashes={sample_hash: 5})
    client = TestClient(create_app(Wav2Vec2AasistDetector(use_hf=False), reputation_store=store))

    hit = client.post("/check-caller-hash", json={"number_hash": sample_hash})
    assert hit.status_code == 200
    assert hit.json()["reported"] is True
    assert 0.5 <= hit.json()["reputation_score"] <= 0.99

    miss = client.post("/check-caller-hash", json={"number_hash": other_hash})
    assert miss.status_code == 200
    assert miss.json()["reported"] is False
    assert miss.json()["reputation_score"] == 0.0


def test_check_caller_hash_rejects_raw_phone_numbers() -> None:
    client = TestClient(create_app(Wav2Vec2AasistDetector(use_hf=False)))
    resp = client.post("/check-caller-hash", json={"number_hash": "+919876543210"})
    assert resp.status_code == 422
