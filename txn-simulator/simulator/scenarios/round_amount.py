"""ROUND_AMOUNT_PATTERN: structuring. Repeated amounts just under a common limit
(Rs 9,999 / 49,999) to stay below review thresholds."""
from __future__ import annotations

from datetime import datetime

from ..traffic import TxnFactory
from .base import Step, fake_vpa

NAME = "ROUND_AMOUNT_PATTERN"
AMOUNTS = (9_999.0, 9_990.0, 9_950.0, 49_999.0, 49_990.0)


def build(f: TxnFactory, now: datetime) -> list[Step]:
    rng = f.rng
    victim = f.pop.user_with_history(min_txns=1) or f.pop.random_user()
    n = rng.randint(3, 5)
    base = rng.choice(AMOUNTS[:3]) if rng.random() < 0.7 else rng.choice(AMOUNTS[3:])
    steps: list[Step] = []
    offset = 0.0
    for _ in range(n):
        payee = fake_vpa(rng, "rcv")
        steps.append((offset, lambda ts, p=payee: f.build(payer=victim, payee_vpa=p, amount=base, ts=ts, label=NAME)))
        offset += rng.uniform(60, 400)    # whole burst stays inside the 1-hour window
    return steps
