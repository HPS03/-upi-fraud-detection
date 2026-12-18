"""Feature definitions: the single place where an ML feature is defined.

The detector (Java, FeatureExtractor + record_txn.lua) computes these features
live; `FeatureState` below is a Python port used to build TRAINING data. If
the two ever disagree, the model is scored on different numbers than it was
trained on (training/serving skew). tests/fixtures/feature_parity.json is
checked by BOTH the pytest suite and the Java FeatureExtractorParityTest to
keep them in step.

Features (raw, as sent by the detector):
  amount_zscore          (amount - payer mean) / max(std, 10% of mean, 1); 0 with < 2 past payments; clamped to +/-50
  hour_of_day            IST hour of the event timestamp
  txn_count_10m          payer's PAY txns in the last 10 min (including this one if it is a PAY)
  is_new_device          1 if payer has known devices and this one is not among them (PAY only)
  distance_from_last_km  km from the payer's previous payment location (PAY only, 0 if unknown)
  payee_fanin_10m        distinct payers that paid this payee in the last 10 min
"""
from __future__ import annotations

import math
from collections import defaultdict, deque
from dataclasses import dataclass, field
from datetime import datetime, timedelta, timezone

import numpy as np

FEATURES = ["amount_zscore", "hour_of_day", "txn_count_10m", "is_new_device",
            "distance_from_last_km", "payee_fanin_10m"]
IST = timezone(timedelta(hours=5, minutes=30))
MAX_ZSCORE = 50.0
WINDOW_MS = 600_000
EARTH_RADIUS_KM = 6371.0


def haversine_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp, dl = p2 - p1, math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * EARTH_RADIUS_KM * math.asin(math.sqrt(a))


def amount_zscore(amount: float, prev_count: int, prev_sum: float, prev_sumsq: float) -> float:
    """Mirror of FeatureExtractor.amountZscore (Java)."""
    if prev_count < 2:
        return 0.0
    mean = prev_sum / prev_count
    std = math.sqrt(max(prev_sumsq / prev_count - mean * mean, 0.0))
    std = max(std, 0.1 * mean, 1.0)
    return max(-MAX_ZSCORE, min(MAX_ZSCORE, (amount - mean) / std))


def to_matrix(rows: list[dict]) -> np.ndarray:
    """Raw features -> model input. log1p tames the long tails of counts and
    distances, so a split at 'distance > 1,000 km' is as easy to find as one
    at '> 10 km'. Applied identically at training and scoring time."""
    x = np.array([[r[f] for f in FEATURES] for r in rows], dtype=float)
    x[:, 0] = np.clip(x[:, 0], -MAX_ZSCORE, MAX_ZSCORE)
    for col in (2, 4, 5):
        x[:, col] = np.log1p(np.maximum(x[:, col], 0))
    return x


@dataclass
class _Payer:
    times: deque = field(default_factory=deque)     # PAY timestamps in the last 10 min
    count: int = 0
    total: float = 0.0
    total_sq: float = 0.0
    last: tuple[float, float] | None = None
    devices: set = field(default_factory=set)


def compute_features(t: dict, ctx: dict) -> dict:
    """Pure: txn + context -> features. Mirrors FeatureExtractor.extract (Java).

    ctx keys (same meaning as the Java DetectionContext): prevTxnCount,
    prevAmountSum, prevAmountSumSq, lastLatitude, lastLongitude,
    knownDeviceCount, deviceKnown, txnCountHistoryWindow, payeeFanInCount.
    """
    is_pay = t["txnType"] == "PAY"
    new_device = is_pay and ctx["knownDeviceCount"] > 0 and not ctx["deviceKnown"]
    has_last = ctx.get("lastLatitude") is not None and ctx.get("lastLongitude") is not None
    dist = haversine_km(ctx["lastLatitude"], ctx["lastLongitude"], t["latitude"], t["longitude"]) \
        if (is_pay and has_last and t.get("latitude") is not None) else 0.0
    ts = datetime.fromisoformat(t["timestamp"].replace("Z", "+00:00"))
    return {
        "amount_zscore": amount_zscore(t["amount"], ctx["prevTxnCount"], ctx["prevAmountSum"], ctx["prevAmountSumSq"]),
        "hour_of_day": ts.astimezone(IST).hour,
        "txn_count_10m": ctx["txnCountHistoryWindow"],
        "is_new_device": int(new_device),
        "distance_from_last_km": dist,
        "payee_fanin_10m": ctx["payeeFanInCount"],
    }


class FeatureState:
    """Python port of the detector's Redis windows (record_txn.lua) + FeatureExtractor."""

    def __init__(self):
        self.payers: dict[str, _Payer] = defaultdict(_Payer)
        self.fanin: dict[str, dict[str, int]] = defaultdict(dict)   # payee -> {payer: last ts ms}

    @staticmethod
    def _ts_ms(ts: str) -> int:
        return int(datetime.fromisoformat(ts.replace("Z", "+00:00")).timestamp() * 1000)

    def process(self, t: dict) -> dict:
        """Features for txn `t` (simulator JSON dict), then record it, exactly like the Lua script."""
        ts = self._ts_ms(t["timestamp"])
        p = self.payers[t["payerVpa"]]
        is_pay = t["txnType"] == "PAY"
        before = dict(prevTxnCount=p.count, prevAmountSum=p.total, prevAmountSumSq=p.total_sq,
                      lastLatitude=p.last[0] if p.last else None, lastLongitude=p.last[1] if p.last else None,
                      knownDeviceCount=len(p.devices), deviceKnown=t["deviceId"] in p.devices)

        if is_pay:
            p.times.append(ts)
            p.count += 1
            p.total += t["amount"]
            p.total_sq += t["amount"] ** 2
            p.last = (t["latitude"], t["longitude"])
            p.devices.add(t["deviceId"])
            self.fanin[t["payeeVpa"]][t["payerVpa"]] = ts

        while p.times and p.times[0] < ts - WINDOW_MS:
            p.times.popleft()
        payers = self.fanin.get(t["payeeVpa"], {})
        fanin = sum(1 for v in payers.values() if v >= ts - WINDOW_MS)
        if len(payers) > 64:          # trim old entries now and then (ZREMRANGEBYSCORE equivalent)
            for k in [k for k, v in payers.items() if v < ts - WINDOW_MS]:
                del payers[k]

        before["txnCountHistoryWindow"] = sum(1 for x in p.times if x >= ts - WINDOW_MS)
        before["payeeFanInCount"] = fanin
        return compute_features(t, before)
