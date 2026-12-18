"""Model behaviour and API contract. Trains a small model once per session
(about 10 s) so the tests don't depend on a pre-built artifact."""
import pytest
from fastapi.testclient import TestClient

from app import main
from app.model import AnomalyModel
from training import train

# Typical at the simulated rate (1 payment per user every ~100 s): ~6 payments
# in 10 min, paying a merchant that ~50 people paid in the same window.
NORMAL = {"amount_zscore": 0.0, "hour_of_day": 14, "txn_count_10m": 6, "is_new_device": 0,
          "distance_from_last_km": 6.0, "payee_fanin_10m": 50}
TAKEOVER = {"amount_zscore": 40.0, "hour_of_day": 3, "txn_count_10m": 1, "is_new_device": 1,
            "distance_from_last_km": 1150.0, "payee_fanin_10m": 1}


@pytest.fixture(scope="session")
def model(tmp_path_factory):
    out = tmp_path_factory.mktemp("model")
    train.main(["--out", str(out), "--hours", "4", "--trees", "100"])
    return AnomalyModel.load(out)


@pytest.fixture()
def client(model):
    main.set_model(model)
    with TestClient(main.app) as c:
        main.set_model(model)       # startup hook may have reset it
        yield c


def test_anomalous_scores_higher_than_normal(model):
    normal, takeover = model.score([NORMAL, TAKEOVER])
    assert normal.anomaly_score < 0.5
    assert takeover.anomaly_score > 0.65
    assert normal.top_features == []                           # rows below 0.5 are not explained


def test_explanation_names_the_unusual_features(model):
    r = model.score([TAKEOVER])[0]
    names = [f["feature"] for f in r.top_features]
    assert 1 <= len(names) <= 3
    assert names[0] in {"amount_zscore", "hour_of_day", "is_new_device", "distance_from_last_km"}
    contributions = [f["contribution"] for f in r.top_features]
    assert contributions == sorted(contributions, reverse=True)


def test_model_is_deterministic(model, tmp_path):
    train.main(["--out", str(tmp_path), "--hours", "4", "--trees", "100"])
    again = AnomalyModel.load(tmp_path)
    assert again.score([TAKEOVER])[0].anomaly_score == model.score([TAKEOVER])[0].anomaly_score


def test_score_endpoint(client):
    r = client.post("/score", json={**TAKEOVER, "txn_id": "T1"})
    assert r.status_code == 200
    body = r.json()
    assert body["txn_id"] == "T1"
    assert 0 < body["anomaly_score"] <= 1
    assert body["top_features"]
    assert body["model_version"].startswith("iforest")


def test_batch_endpoint_preserves_order_and_ids(client):
    r = client.post("/score/batch", json={"items": [{**NORMAL, "txn_id": "a"}, {**TAKEOVER, "txn_id": "b"}]})
    assert r.status_code == 200
    res = r.json()["results"]
    assert [x["txn_id"] for x in res] == ["a", "b"]
    assert res[0]["anomaly_score"] < res[1]["anomaly_score"]


def test_validation_rejects_bad_input(client):
    assert client.post("/score", json={**NORMAL, "hour_of_day": 25}).status_code == 422
    assert client.post("/score", json={"amount_zscore": 1}).status_code == 422


def test_health_and_metrics(client):
    assert client.get("/health").json()["model_loaded"] is True
    client.post("/score", json=NORMAL)
    assert "ml_transactions_scored_total" in client.get("/metrics").text


def test_no_model_returns_503_for_circuit_breaker(model):
    with TestClient(main.app) as c:
        main.set_model(None)
        assert c.get("/health").json()["model_loaded"] is False
        assert c.post("/score", json=NORMAL).status_code == 503
    main.set_model(model)


def test_fast_forest_matches_sklearn_exactly(model):
    import numpy as np
    from app.features import to_matrix
    rng = np.random.default_rng(0)
    rows = [{"amount_zscore": float(rng.normal(0, 5)), "hour_of_day": int(rng.integers(0, 24)),
             "txn_count_10m": int(rng.integers(0, 20)), "is_new_device": int(rng.integers(0, 2)),
             "distance_from_last_km": float(rng.exponential(200)), "payee_fanin_10m": int(rng.integers(0, 300))}
            for _ in range(500)]
    x = to_matrix(rows + [NORMAL, TAKEOVER])
    np.testing.assert_allclose(model.fast.score_samples(x), model.forest.score_samples(x), rtol=0, atol=1e-12)
