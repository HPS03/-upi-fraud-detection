import json
from pathlib import Path

import numpy as np
import pytest

from app.features import FEATURES, FeatureState, amount_zscore, compute_features, to_matrix

CASES = json.loads((Path(__file__).parent / "fixtures" / "feature_parity.json").read_text())["cases"]


@pytest.mark.parametrize("case", CASES, ids=[c["name"] for c in CASES])
def test_parity_fixture(case):
    got = compute_features(case["txn"], case["context"])
    for name, expected in case["expected"].items():
        assert got[name] == pytest.approx(expected, abs=1e-3), name


def test_zscore_floor_and_clamp():
    assert amount_zscore(600, 10, 5000, 10 * 500 ** 2) == pytest.approx(2.0)    # std floored at 10% of mean
    assert amount_zscore(10 ** 9, 10, 1000, 10 * 100 ** 2) == 50.0
    assert amount_zscore(100, 1, 100, 10_000) == 0.0


def _txn(payer, payee, amount, ts, device="d1", lat=19.0, lon=72.8, typ="PAY"):
    return {"payerVpa": payer, "payeeVpa": payee, "amount": amount, "timestamp": ts, "deviceId": device,
            "latitude": lat, "longitude": lon, "txnType": typ}


def test_feature_state_mirrors_window_semantics():
    s = FeatureState()
    f1 = s.process(_txn("a", "m", 100, "2026-10-21T06:00:00Z"))
    f2 = s.process(_txn("a", "m", 100, "2026-10-21T06:01:00Z", device="d2", lat=28.6, lon=77.2))
    f3 = s.process(_txn("b", "m", 100, "2026-10-21T06:02:00Z"))
    f4 = s.process(_txn("a", "x", 100, "2026-10-21T06:20:00Z"))
    assert f1["is_new_device"] == 0                     # first device of a new payer is not "new"
    assert f2["is_new_device"] == 1
    assert f2["distance_from_last_km"] > 1000
    assert f2["txn_count_10m"] == 2
    assert f3["payee_fanin_10m"] == 2                   # distinct payers a, b
    assert f4["txn_count_10m"] == 1                     # older ones left the 10-min window


def test_collect_does_not_update_payer_history():
    s = FeatureState()
    s.process(_txn("a", "req", 999, "2026-10-21T06:00:00Z", device="fraud-dev", typ="COLLECT"))
    f = s.process(_txn("a", "m", 100, "2026-10-21T06:01:00Z", device="own"))
    assert f["is_new_device"] == 0 and f["txn_count_10m"] == 1


def test_to_matrix_log_transforms_counts_and_distance():
    row = {"amount_zscore": 99, "hour_of_day": 3, "txn_count_10m": 0, "is_new_device": 1,
           "distance_from_last_km": np.e - 1, "payee_fanin_10m": 0}
    x = to_matrix([row])
    assert x.shape == (1, len(FEATURES))
    assert x[0, 0] == 50                    # clamped
    assert x[0, 4] == pytest.approx(1.0)    # log1p(e - 1)
