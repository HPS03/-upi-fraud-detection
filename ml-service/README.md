# ml-service

FastAPI + scikit-learn Isolation Forest. Returns an anomaly score (0-1) and the
features that made a transaction look unusual.

```bash
cd ml-service  # from the repository root
python -m pip install -r requirements-dev.txt
python -m pytest -q
PYTHONPATH=.:../txn-simulator python -m training.train --out models   # ~1 min, deterministic
MODEL_DIR=models uvicorn app.main:app --port 8000
```

```bash
curl -s localhost:8000/score -H 'content-type: application/json' -d '{
  "amount_zscore": 40, "hour_of_day": 3, "txn_count_10m": 1, "is_new_device": 1,
  "distance_from_last_km": 1150, "payee_fanin_10m": 1}'
# {"anomaly_score":0.75,"top_features":[{"feature":"amount_zscore","value":40.0,"contribution":0.13}, ...]}
```

- **Training data:** the simulator's normal traffic (fraud injection off) over
  a simulated day. Features come from `app/features.py`, a port of the
  detector's feature code. `tests/fixtures/feature_parity.json` provides reference
  inputs and outputs for checking feature calculations across languages.
- **Score:** `-score_samples(x)`, the score from the Isolation Forest paper:
  normal traffic is about 0.45, anomalies approach 1.
- **Explanation:** each feature is replaced by its training median and the row
  is re-scored. The score drop is that feature's contribution.
- **`GET /model`** shows the score percentiles on normal traffic and on each
  injected fraud scenario.
