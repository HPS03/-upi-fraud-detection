"""Shared types for fraud scenarios.

A scenario returns a list of (offset_seconds, builder) pairs. The engine calls
each builder when its offset is due, passing the emission time, so every
transaction carries a realistic event timestamp. Builders run lazily, which
also lets one step depend on state created by an earlier step.
"""
from __future__ import annotations

import random
from datetime import datetime
from typing import Callable

from ..models import Transaction

Builder = Callable[[datetime], Transaction]
Step = tuple[float, Builder]

FRAUD_HANDLES = ("ybl", "paytm", "axl", "ibl")


def fake_vpa(rng: random.Random, prefix: str) -> str:
    """A throwaway account, e.g. the mule or the fraudster's own VPA."""
    return f"{prefix}{rng.randint(10_000, 99_999)}@{rng.choice(FRAUD_HANDLES)}"


def spread(rng: random.Random, n: int, total_seconds: float) -> list[float]:
    """n sorted offsets spread randomly across total_seconds, starting at 0."""
    return sorted([0.0] + [rng.uniform(0, total_seconds) for _ in range(n - 1)])
