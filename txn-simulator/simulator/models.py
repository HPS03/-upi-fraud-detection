"""The transaction event published to Kafka.

This JSON shape is the contract between the simulator and the detector
(`TransactionEvent` in Java). Field names are camelCase to match Java records.
"""
from __future__ import annotations

from dataclasses import dataclass, asdict
from datetime import datetime, timezone

PAY = "PAY"
COLLECT = "COLLECT"
P2P = "P2P"   # merchantCategory for person-to-person transfers


@dataclass(slots=True)
class Transaction:
    txnId: str
    payerVpa: str
    payeeVpa: str
    amount: float                 # INR, 2 decimals
    timestamp: str                # event time, ISO-8601 UTC
    deviceId: str
    ipAddress: str
    latitude: float
    longitude: float
    city: str
    txnType: str                  # PAY | COLLECT
    merchantCategory: str         # P2P or a merchant category such as GROCERY
    bankCode: str
    # Ground truth for EVALUATION ONLY. None = normal traffic, otherwise the
    # injected scenario name. The detector stores it but never reads it.
    simulatedLabel: str | None = None
    # Wall-clock time the simulator handed the message to Kafka (epoch ms).
    # Used to measure end-to-end latency (produced -> alert on dashboard).
    producedAtMs: int = 0

    def to_dict(self) -> dict:
        return asdict(self)


def iso_utc(ts: datetime) -> str:
    """ISO-8601 with millisecond precision and a Z suffix, e.g. 2026-10-21T12:00:00.123Z."""
    return ts.astimezone(timezone.utc).isoformat(timespec="milliseconds").replace("+00:00", "Z")
