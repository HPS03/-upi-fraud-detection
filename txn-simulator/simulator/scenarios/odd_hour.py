"""ODD_HOUR_SPIKE: a payment between 1 and 5 AM IST, many times larger than the
user's average. The event timestamp is set to the most recent 1-5 AM slot,
so the scenario can be demonstrated at any time of day."""
from __future__ import annotations

from datetime import datetime, timedelta

from ..traffic import IST, TxnFactory
from .base import Step, fake_vpa

NAME = "ODD_HOUR_SPIKE"


def most_recent_odd_hour(now: datetime, hour: int, minute: int) -> datetime:
    candidate = now.astimezone(IST).replace(hour=hour, minute=minute, second=0, microsecond=0)
    if candidate > now:
        candidate -= timedelta(days=1)
    return candidate


def build(f: TxnFactory, now: datetime) -> list[Step]:
    rng = f.rng
    victim = f.pop.user_with_history(min_txns=5)
    if victim is None:
        return []
    multiplier = rng.uniform(10, 25)
    amount = round(max(6_000, victim.average_amount * multiplier), 2)
    hour, minute = rng.randint(1, 4), rng.randint(0, 59)
    payee = fake_vpa(rng, "night")
    return [(0.0, lambda ts: f.build(payer=victim, payee_vpa=payee, amount=amount,
                                      ts=most_recent_odd_hour(ts, hour, minute), label=NAME))]
