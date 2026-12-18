"""Builds training data from the simulator's NORMAL traffic.

The simulator is run on a virtual clock for a full simulated day (so every hour
of the day is represented) with fraud injection OFF. Each transaction then
goes through FeatureState, the Python port of the detector's feature logic.
Isolation Forest is unsupervised: it learns what normal looks like, and
anything far from that is anomalous, including fraud patterns no one
has written a rule for yet.
"""
from __future__ import annotations

from datetime import datetime, timezone

from app.features import FeatureState
from simulator.engine import Engine, VirtualClock


def normal_feature_rows(users: int = 2000, tps: float = 20, hours: float = 24, seed: int = 42,
                        warmup_fraction: float = 0.0, keep_every: int = 4) -> list[dict]:
    # Per-user rate (tps/users = 1 txn per user every 100 s) and merchant fan-in
    # match the live demo (5,000 users at 50 TPS) and the load test (100,000 at
    # 1,000 TPS), so window counts have the same magnitudes at training time
    # as in production. Every txn updates the state; 1 in `keep_every` rows is
    # kept for fitting (consecutive rows are highly correlated anyway).
    engine = Engine(users, tps, fraud_rate=0.0, seed=seed)
    start = datetime(2026, 1, 5, 18, 30, tzinfo=timezone.utc)    # midnight IST
    state = FeatureState()
    rows = []
    total = int(tps * hours * 3600)
    warmup = int(total * warmup_fraction)
    for i, txn in enumerate(engine.run(VirtualClock(start), limit=total)):
        f = state.process(txn.to_dict())
        # The cold start (nobody has history yet) is KEPT by default: new users are
        # a normal production state, and a freshly started stack looks exactly like it.
        if i >= warmup and i % keep_every == 0:
            rows.append(f)
    return rows


def fraud_feature_rows(users: int = 2000, tps: float = 20, hours: float = 3, seed: int = 7,
                       fraud_rate: float = 0.05) -> tuple[list[dict], list[str | None]]:
    """Labelled mixed traffic, used only to REPORT how well scores separate (never to train)."""
    engine = Engine(users, tps, fraud_rate=fraud_rate, seed=seed)
    start = datetime(2026, 1, 5, 18, 30, tzinfo=timezone.utc)
    state = FeatureState()
    rows, labels = [], []
    for txn in engine.run(VirtualClock(start), limit=int(tps * hours * 3600)):
        d = txn.to_dict()
        rows.append(state.process(d))
        labels.append(d["simulatedLabel"])
    return rows, labels
