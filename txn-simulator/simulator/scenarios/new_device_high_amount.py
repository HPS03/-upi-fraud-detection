"""HIGH_AMOUNT_NEW_DEVICE: account takeover. After a SIM swap or OTP phishing,
the attacker registers the victim's UPI on a NEW device and immediately
moves a large amount."""
from __future__ import annotations

from datetime import datetime

from ..population import new_device_id
from ..traffic import TxnFactory
from .base import Step, fake_vpa

NAME = "HIGH_AMOUNT_NEW_DEVICE"


def build(f: TxnFactory, now: datetime) -> list[Step]:
    rng = f.rng
    victim = f.pop.user_with_history(min_txns=1)
    if victim is None:
        return []
    device = new_device_id(rng)
    amount = round(rng.uniform(25_000, 95_000), 2)
    payee = fake_vpa(rng, "acct")
    return [(0.0, lambda ts: f.build(payer=victim, payee_vpa=payee, amount=amount, ts=ts,
                                      device=device, label=NAME))]
