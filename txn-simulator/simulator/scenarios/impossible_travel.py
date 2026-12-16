"""IMPOSSIBLE_TRAVEL: a normal payment at home, then minutes later a payment
from a city 800+ km away (cloned credentials used elsewhere). Only the
second transaction is fraudulent; the first is ordinary traffic."""
from __future__ import annotations

from datetime import datetime

from ..geo import far_city, jitter
from ..traffic import TxnFactory
from .base import Step, fake_vpa

NAME = "IMPOSSIBLE_TRAVEL"


def build(f: TxnFactory, now: datetime) -> list[Step]:
    rng = f.rng
    victim = f.pop.user_with_history(min_txns=1) or f.pop.random_user()
    merchant = rng.choice(f.pop.merchants)
    remote = far_city(rng, victim.home)
    gap = rng.uniform(60, 600)   # 1-10 minutes later
    amount = round(rng.uniform(2_000, 18_000), 2)
    payee = fake_vpa(rng, "shop")
    ip = f"{rng.choice([45, 103, 185])}.{rng.randint(1, 254)}.{rng.randint(1, 254)}.{rng.randint(2, 254)}"
    return [
        (0.0, lambda ts: f.build(payer=victim, payee_vpa=merchant.vpa, amount=round(rng.uniform(100, 900), 2),
                                 ts=ts, category=merchant.category)),
        (gap, lambda ts: f.build(payer=victim, payee_vpa=payee, amount=amount, ts=ts,
                                 location=jitter(rng, remote, 5), city=remote.name, ip=ip, label=NAME)),
    ]
