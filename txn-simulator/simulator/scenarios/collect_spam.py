"""COLLECT_SPAM: a fraudster sends UPI COLLECT (payment request) messages to
many strangers hoping some approve them by mistake ("enter PIN to receive")."""
from __future__ import annotations

from datetime import datetime

from ..models import COLLECT
from ..traffic import TxnFactory
from .base import Step, fake_vpa, spread

NAME = "COLLECT_SPAM"


def build(f: TxnFactory, now: datetime) -> list[Step]:
    rng = f.rng
    fraudster = fake_vpa(rng, "refund.help")
    device = "dev-spam" + str(rng.randint(100_000, 999_999))
    city = rng.choice(f.pop.users).home
    n = rng.randint(12, 20)
    targets = rng.sample(f.pop.users, k=n)
    steps: list[Step] = []
    for offset, target in zip(spread(rng, n, rng.uniform(90, 300)), targets):
        amount = float(rng.choice([999, 1_999, 2_499, 4_999, 9_999]))
        steps.append((offset, lambda ts, t=target, a=amount:
                      f.build(payer=None, payer_vpa=t.vpa, payee_vpa=fraudster, amount=a, ts=ts,
                              txn_type=COLLECT, device=device, location=(city.lat, city.lon),
                              city=city.name, ip=f"103.21.{rng.randint(1, 254)}.{rng.randint(2, 254)}",
                              bank_code=t.bank_code, label=NAME)))
    return steps
