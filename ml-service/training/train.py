"""Train the Isolation Forest and save it with metadata.

    python -m training.train --out models/

Deterministic (fixed seeds), so a Docker build always produces the same model.
"""
from __future__ import annotations

import argparse
import time
from collections import defaultdict

import numpy as np
from sklearn.ensemble import IsolationForest

from app.features import FEATURES, to_matrix
from app.model import AnomalyModel
from training.generate_data import fraud_feature_rows, normal_feature_rows


def main(argv: list[str] | None = None) -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="models")
    ap.add_argument("--hours", type=float, default=24)
    ap.add_argument("--seed", type=int, default=42)
    ap.add_argument("--trees", type=int, default=200)
    a = ap.parse_args(argv)

    t0 = time.time()
    rows = normal_feature_rows(hours=a.hours, seed=a.seed)
    x = to_matrix(rows)
    print(f"generated {len(rows)} normal rows in {time.time() - t0:.1f}s")

    forest = IsolationForest(
        n_estimators=a.trees,
        max_samples=512,          # IF works on small subsamples; more data per tree does not help much
        contamination="auto",     # we use the raw score, not sklearn's binary predict()
        random_state=a.seed,
        n_jobs=-1,
    )
    forest.fit(x)
    forest.n_jobs = 1             # scoring small batches is faster single-threaded
    medians = np.median(x, axis=0)

    model = AnomalyModel(forest, medians, {})
    normal_scores = model.raw_scores(x)

    # Report separation on labelled traffic (evaluation only, not training).
    mixed, labels = fraud_feature_rows()
    mixed_scores = model.raw_scores(to_matrix(mixed))
    by_label: dict[str, list[float]] = defaultdict(list)
    for s, lab in zip(mixed_scores, labels):
        by_label[lab or "NORMAL"].append(float(s))

    pct = lambda v, q: round(float(np.percentile(v, q)), 4)   # noqa: E731
    model.metadata = {
        "model_version": f"iforest-v1-seed{a.seed}-{a.trees}t",
        "features": FEATURES,
        "trained_rows": len(rows),
        "trained_at_unix": int(time.time()),
        "normal_score_percentiles": {f"p{q}": pct(normal_scores, q) for q in (50, 90, 99, 99.9)},
        "score_by_label": {k: {"n": len(v), "p50": pct(v, 50), "p90": pct(v, 90)} for k, v in sorted(by_label.items())},
    }
    model.save(a.out)
    print(f"saved model to {a.out} in {time.time() - t0:.1f}s")
    for k, v in model.metadata["normal_score_percentiles"].items():
        print(f"  normal {k}: {v}")
    for k, v in model.metadata["score_by_label"].items():
        print(f"  {k:24s} n={v['n']:6d} p50={v['p50']} p90={v['p90']}")


if __name__ == "__main__":
    main()
