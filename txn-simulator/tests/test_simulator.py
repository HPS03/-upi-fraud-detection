"""Simulator tests run on a VirtualClock: no Kafka, no sleeping."""
from __future__ import annotations

import csv
from collections import defaultdict
from datetime import datetime, timedelta, timezone

import pytest

from simulator.engine import generate
from simulator.geo import haversine_km
from simulator.models import COLLECT, P2P, PAY
from simulator.paysim_replay import map_row
from simulator.scenarios import SCENARIOS
from simulator.traffic import IST

START = datetime(2026, 10, 21, 6, 30, tzinfo=timezone.utc)   # 12:00 IST, daytime
REQUIRED = {"txnId", "payerVpa", "payeeVpa", "amount", "timestamp", "deviceId", "ipAddress",
            "latitude", "longitude", "city", "txnType", "merchantCategory", "bankCode", "simulatedLabel"}


def ts(t) -> datetime:
    return datetime.fromisoformat(t.timestamp.replace("Z", "+00:00"))


def only(scenario: str, n: int = 3000, rate: float = 0.05, seed: int = 7):
    # Low TPS = a long simulated window, so multi-minute scenarios complete.
    return generate(n, users=1000, tps=5, fraud_rate=rate, seed=seed, scenarios=[scenario], start=START)


def test_schema_and_types():
    for t in generate(500, start=START):
        d = t.to_dict()
        assert REQUIRED <= d.keys()
        assert d["amount"] > 0
        assert d["txnType"] in (PAY, COLLECT)
        assert "@" in d["payerVpa"] and "@" in d["payeeVpa"]
        assert d["timestamp"].endswith("Z")


def test_same_seed_is_reproducible_and_different_seed_is_not():
    def content(seed):
        return [{k: v for k, v in t.to_dict().items() if k != "txnId"} for t in generate(300, seed=seed, start=START)]
    assert content(1) == content(1)
    assert content(1) != content(2)


def test_txn_ids_are_unique_across_runs_with_the_same_seed():
    # Otherwise restarting the simulator would replay ids the detector already stored.
    a = {t.txnId for t in generate(300, seed=1, start=START)}
    b = {t.txnId for t in generate(300, seed=1, start=START)}
    assert len(a) == 300 and not (a & b)


def test_no_fraud_injected_when_rate_is_zero():
    assert all(t.simulatedLabel is None for t in generate(2000, fraud_rate=0.0, start=START))


@pytest.mark.parametrize("rate", [0.01, 0.05])
def test_realised_fraud_rate_tracks_target(rate):
    txns = generate(20_000, users=3000, tps=10, fraud_rate=rate, start=START)
    realised = sum(t.simulatedLabel is not None for t in txns) / len(txns)
    assert rate * 0.6 <= realised <= rate * 1.4


def test_normal_users_are_consistent():
    """Normal traffic: payers mostly use one device and stay near home."""
    txns = [t for t in generate(5000, fraud_rate=0, users=300, start=START) if t.txnType == PAY]
    devices, cities = defaultdict(set), defaultdict(set)
    for t in txns:
        devices[t.payerVpa].add(t.deviceId)
        cities[t.payerVpa].add(t.city)
    assert all(len(c) == 1 for c in cities.values())
    assert sum(len(d) for d in devices.values()) / len(devices) < 1.5


def test_velocity_scenario_bursts_more_than_5_in_60s():
    txns = [t for t in only("VELOCITY") if t.simulatedLabel == "VELOCITY"]
    by_payer = defaultdict(list)
    for t in txns:
        by_payer[t.payerVpa].append(ts(t))
    # Some payer has >= 8 labelled payments inside one 60-second window
    # (a victim can be hit by more than one burst, so look for a dense window).
    def densest(times):
        times = sorted(times)
        return max(sum(1 for u in times if t <= u <= t + timedelta(seconds=60)) for t in times)
    assert max(densest(v) for v in by_payer.values()) >= 8


def test_mule_scenario_fans_in_from_many_distinct_payers():
    txns = [t for t in only("MULE_FAN_IN") if t.simulatedLabel == "MULE_FAN_IN"]
    payers = defaultdict(set)
    for t in txns:
        payers[t.payeeVpa].add(t.payerVpa)
    mule, senders = max(payers.items(), key=lambda kv: len(kv[1]))
    assert len(senders) >= 10
    assert mule.startswith("mule")
    # ... and the mule cashes out to another account
    assert any(t.payerVpa == mule for t in txns)


def test_impossible_travel_scenario_implies_speed_over_500_kmh():
    txns = only("IMPOSSIBLE_TRAVEL")
    last = {}
    found = False
    for t in txns:
        if t.txnType != PAY:
            continue
        prev = last.get(t.payerVpa)
        if t.simulatedLabel == "IMPOSSIBLE_TRAVEL" and prev:
            km = haversine_km(prev.latitude, prev.longitude, t.latitude, t.longitude)
            hours = (ts(t) - ts(prev)).total_seconds() / 3600
            assert km / hours > 500
            found = True
        last[t.payerVpa] = t
    assert found


def test_account_takeover_uses_a_new_device_and_a_large_amount():
    txns = only("HIGH_AMOUNT_NEW_DEVICE")
    seen_devices = defaultdict(set)
    hits = 0
    for t in txns:
        if t.simulatedLabel == "HIGH_AMOUNT_NEW_DEVICE":
            assert t.deviceId not in seen_devices[t.payerVpa]
            assert t.amount >= 25_000
            hits += 1
        seen_devices[t.payerVpa].add(t.deviceId)
    assert hits > 0


def test_odd_hour_scenario_is_between_1_and_5_am_ist():
    hits = [t for t in only("ODD_HOUR_SPIKE", n=6000) if t.simulatedLabel == "ODD_HOUR_SPIKE"]
    assert hits
    for t in hits:
        assert 1 <= ts(t).astimezone(IST).hour < 5
        assert t.amount >= 6000


def test_round_amount_scenario_repeats_just_under_limit():
    hits = [t for t in only("ROUND_AMOUNT_PATTERN") if t.simulatedLabel == "ROUND_AMOUNT_PATTERN"]
    assert hits
    assert all(t.amount in (9_999, 9_990, 9_950, 49_999, 49_990) for t in hits)


def test_collect_spam_targets_many_distinct_users():
    hits = [t for t in only("COLLECT_SPAM") if t.simulatedLabel == "COLLECT_SPAM"]
    targets = defaultdict(set)
    for t in hits:
        assert t.txnType == COLLECT
        targets[t.payeeVpa].add(t.payerVpa)
    assert max(len(v) for v in targets.values()) >= 12


def test_every_scenario_name_is_a_rule_code():
    assert set(SCENARIOS) == {"VELOCITY", "MULE_FAN_IN", "IMPOSSIBLE_TRAVEL", "HIGH_AMOUNT_NEW_DEVICE",
                              "ODD_HOUR_SPIKE", "ROUND_AMOUNT_PATTERN", "COLLECT_SPAM"}


def test_paysim_row_mapping(tmp_path):
    path = tmp_path / "ps.csv"
    with open(path, "w", newline="") as fh:
        w = csv.writer(fh)
        w.writerow(["step", "type", "amount", "nameOrig", "oldbalanceOrg", "newbalanceOrig",
                    "nameDest", "oldbalanceDest", "newbalanceDest", "isFraud", "isFlaggedFraud"])
        w.writerow([1, "TRANSFER", "181.00", "C1305486145", 181, 0, "C553264065", 0, 0, 1, 0])
        w.writerow([1, "CASH_IN", "50.00", "C1", 0, 50, "M2", 0, 0, 0, 0])
    with open(path) as fh:
        rows = list(csv.DictReader(fh))
    t = map_row(rows[0], START, 0)
    assert t.payerVpa == "c1305486145@paysim"
    assert t.simulatedLabel == "PAYSIM_FRAUD"
    assert t.merchantCategory == P2P
    assert map_row(rows[0], START, 0).deviceId == t.deviceId     # deterministic per account
    assert map_row(rows[1], START, 1) is None                     # CASH_IN skipped
