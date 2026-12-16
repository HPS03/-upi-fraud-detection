"""VELOCITY: a compromised account fires many payments in under a minute
(malware or a scripted attack draining the account to many payees)."""
from __future__ import annotations

from datetime import datetime

from ..traffic import TxnFactory
from .base import Step, fake_vpa, spread

NAME = "VELOCITY"


def build(f: TxnFactory, now: datetime) -> list[Step]:
    victim = f.pop.user_with_history(min_txns=1) or f.pop.random_user()
    rng = f.rng
    n = rng.randint(8, 12)
    steps: list[Step] = []
    for offset in spread(rng, n, rng.uniform(20, 45)):
        payee = fake_vpa(rng, "pay")
        amount = round(rng.uniform(800, 4_900), 2)
        steps.append((offset, lambda ts, p=payee, a=amount:
                      f.build(payer=victim, payee_vpa=p, amount=a, ts=ts, label=NAME)))
    return steps
