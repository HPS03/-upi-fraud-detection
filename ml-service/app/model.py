"""Isolation Forest wrapper: scoring + per-feature explanations.

anomaly_score = -IsolationForest.score_samples(x), which is the score s(x) from
the original paper (Liu et al., 2008), in (0, 1]:
  * about 0.5 or below: normal (as deep in the trees as a typical point)
  * close to 1: isolated after very few splits, so anomalous
Using the paper's score, rather than a percentile rank, keeps the number
meaningful: most normal traffic stays below the detector's 0.55 floor and
adds no points.

Explanation (perturbation-based): for each feature, replace it with its
training median and re-score. contribution = score_original - score_with_median,
i.e. how much more anomalous THIS value of the feature made the transaction.
Model-agnostic, cheap (one batched predict), and easy to explain in an
interview, unlike SHAP for tree ensembles.
"""
from __future__ import annotations

import json
from dataclasses import dataclass
from pathlib import Path

import joblib
import numpy as np

from .fast_forest import FastForest
from .features import FEATURES, to_matrix

EXPLAIN_MIN_SCORE = 0.55   # only explain transactions that look at least borderline (detector floor is 0.60)
TOP_K = 3
FAST_PATH_MAX_ROWS = 512


@dataclass
class ScoreResult:
    anomaly_score: float
    top_features: list[dict]


class AnomalyModel:
    def __init__(self, forest, medians: np.ndarray, metadata: dict):
        self.forest = forest
        self.fast = FastForest(forest)     # identical scores, ~50x less overhead per call
        self.medians = medians
        self.metadata = metadata

    @property
    def version(self) -> str:
        return self.metadata.get("model_version", "unknown")

    @classmethod
    def load(cls, directory: str | Path) -> "AnomalyModel":
        d = Path(directory)
        bundle = joblib.load(d / "isolation_forest.joblib")
        metadata = json.loads((d / "metadata.json").read_text())
        return cls(bundle["forest"], np.asarray(bundle["medians"]), metadata)

    def save(self, directory: str | Path) -> None:
        d = Path(directory)
        d.mkdir(parents=True, exist_ok=True)
        joblib.dump({"forest": self.forest, "medians": self.medians}, d / "isolation_forest.joblib")
        (d / "metadata.json").write_text(json.dumps(self.metadata, indent=2))

    def raw_scores(self, x: np.ndarray) -> np.ndarray:
        # Vectorised path for the many small calls a streaming detector makes;
        # sklearn's own loop is cheaper per row once inputs get large.
        if x.shape[0] <= FAST_PATH_MAX_ROWS:
            return -self.fast.score_samples(x)
        return -self.forest.score_samples(x)

    def score(self, rows: list[dict]) -> list[ScoreResult]:
        if not rows:
            return []
        x = to_matrix(rows)
        scores = self.raw_scores(x)

        # Build all perturbed copies for the rows worth explaining, then score
        # them in ONE call: per-call overhead dominates for small inputs.
        explain_idx = np.flatnonzero(scores >= EXPLAIN_MIN_SCORE)
        contributions = {}
        if explain_idx.size:
            n_feat = len(FEATURES)
            perturbed = np.repeat(x[explain_idx], n_feat, axis=0)
            for j in range(n_feat):
                perturbed[j::n_feat, j] = self.medians[j]
            p_scores = self.raw_scores(perturbed).reshape(explain_idx.size, n_feat)
            for k, i in enumerate(explain_idx):
                contributions[i] = scores[i] - p_scores[k]

        results = []
        for i, row in enumerate(rows):
            top = []
            if i in contributions:
                order = np.argsort(-contributions[i])
                for j in order[:TOP_K]:
                    c = float(contributions[i][j])
                    if c <= 0:
                        break
                    top.append({"feature": FEATURES[j], "value": round(float(row[FEATURES[j]]), 3),
                                "contribution": round(c, 4)})
            results.append(ScoreResult(round(float(scores[i]), 4), top))
        return results
