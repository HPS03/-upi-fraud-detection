"""Vectorised Isolation Forest scoring.

scikit-learn's IsolationForest.score_samples loops over its trees in Python,
which costs ~12 ms per call regardless of batch size (200 trees x ~60 us).
At 1,000 TPS the detector sends hundreds of small batches per second, so
that fixed cost, not the maths, saturated the CPU.

Here every tree is packed into padded NumPy arrays, and ALL trees are
walked for ALL rows at once: one vectorised step per tree level (depth <= 9
for max_samples=512). The result is identical to sklearn's score_samples
(tests assert equality); only the loop moved from Python into NumPy.

Score (Liu et al. 2008): s(x) = 2 ** (-E[h(x)] / c(psi)), where h(x) is the
depth of the leaf x lands in, plus c(n_leaf) for the unbuilt subtree below
it, and c(n) is the average path length of an unsuccessful BST search.
"""
from __future__ import annotations

import numpy as np


def average_path_length(n: np.ndarray) -> np.ndarray:
    """c(n) as defined in sklearn.ensemble._iforest._average_path_length."""
    n = np.asarray(n, dtype=float)
    out = np.zeros_like(n)
    out[n == 2] = 1.0
    big = n > 2
    out[big] = 2.0 * (np.log(n[big] - 1.0) + np.euler_gamma) - 2.0 * (n[big] - 1.0) / n[big]
    return out


class FastForest:
    def __init__(self, forest):
        trees = [e.tree_ for e in forest.estimators_]
        if any(len(f) != forest.n_features_in_ or list(f) != sorted(f) for f in forest.estimators_features_):
            raise ValueError("feature subsampling is not supported")   # we train with max_features=1.0
        n_trees = len(trees)
        width = max(t.node_count for t in trees)
        self.left = np.full((n_trees, width), -1, dtype=np.int32)
        self.right = np.full((n_trees, width), -1, dtype=np.int32)
        self.feature = np.zeros((n_trees, width), dtype=np.int32)
        self.threshold = np.zeros((n_trees, width))
        # Path length if a row ends in this node: depth + c(samples that reached it).
        self.leaf_value = np.zeros((n_trees, width))
        max_depth = 0
        for i, t in enumerate(trees):
            n = t.node_count
            self.left[i, :n] = t.children_left
            self.right[i, :n] = t.children_right
            self.feature[i, :n] = np.maximum(t.feature, 0)       # leaves have feature -2
            self.threshold[i, :n] = t.threshold
            depth = np.zeros(n)
            for node in range(n):                                # parents always precede children
                for child in (t.children_left[node], t.children_right[node]):
                    if child != -1:
                        depth[child] = depth[node] + 1
            self.leaf_value[i, :n] = depth + average_path_length(t.n_node_samples)
            max_depth = max(max_depth, t.max_depth)
        self.max_depth = max_depth
        self.norm = n_trees * average_path_length(np.array([forest.max_samples_]))[0]
        # Flat views + per-tree offsets: np.take on 1-D arrays is much faster
        # than 2-D fancy indexing.
        self._offsets = (np.arange(n_trees) * width)[:, None]
        self._left, self._right = self.left.ravel(), self.right.ravel()
        self._feature, self._threshold = self.feature.ravel(), self.threshold.ravel()
        self._leaf_value = self.leaf_value.ravel()

    def score_samples(self, x: np.ndarray) -> np.ndarray:
        """Same as IsolationForest.score_samples: the negated anomaly score."""
        x = np.ascontiguousarray(x, dtype=float)
        n_rows, n_features = x.shape
        flat_x = x.ravel()
        row_base = (np.arange(n_rows) * n_features)[None, :]
        idx = np.broadcast_to(self._offsets, (self._offsets.shape[0], n_rows)).copy()   # every tree starts at its root
        for _ in range(self.max_depth):
            left = self._left.take(idx)
            values = flat_x.take(row_base + self._feature.take(idx))
            child = np.where(values <= self._threshold.take(idx), left, self._right.take(idx))
            idx = np.where(left == -1, idx, child + self._offsets)
        path = self._leaf_value.take(idx).sum(axis=0)
        return -(2.0 ** (-path / self.norm))
