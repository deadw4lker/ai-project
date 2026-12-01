"""Salted SHA-256 caller reputation lookup (no raw phone numbers stored or logged)."""

from __future__ import annotations

import os
from dataclasses import dataclass


@dataclass(frozen=True)
class ReputationMatch:
    reported: bool
    reputation_score: float
    report_count: int


def _load_reported_hashes() -> dict[str, int]:
    raw = os.getenv("VOICEGUARD_REPORTED_CALLER_HASHES", "").strip()
    if not raw:
        return {}
    out: dict[str, int] = {}
    for token in raw.split(","):
        cleaned = token.strip().lower()
        if len(cleaned) == 64:
            out[cleaned] = out.get(cleaned, 0) + 5
    return out


class CallerReputationStore:
    """In-memory salted-hash caller reputation table."""

    def __init__(self, initial_hashes: dict[str, int] | None = None) -> None:
        self._hashes: dict[str, int] = dict(initial_hashes or _load_reported_hashes())

    def lookup(self, number_hash: str) -> ReputationMatch:
        normalized = number_hash.strip().lower()
        count = self._hashes.get(normalized, 0)
        if count <= 0:
            return ReputationMatch(reported=False, reputation_score=0.0, report_count=0)
        score = min(0.95, 0.55 + count * 0.08)
        return ReputationMatch(reported=True, reputation_score=round(score, 4), report_count=count)
