"""MULE_FAN_IN: many unrelated victims pay one personal (P2P) account in a few
minutes, typically after a phishing / fake-job / lottery scam. The mule then
forwards the money onward ("cash-out"), which shows up in the network view."""
from __future__ import annotations

from datetime import datetime

from ..traffic import TxnFactory
from .base import Step, fake_vpa, spread

NAME = "MULE_FAN_IN"


def build(f: TxnFactory, now: datetime) -> list[Step]:
    rng = f.rng
    mule = fake_vpa(rng, "mule")
    cashout = fake_vpa(rng, "cashout")
    mule_device = "dev-mule" + str(rng.randint(100_000, 999_999))
    n_victims = rng.randint(10, 18)
    victims = rng.sample(f.pop.users, k=n_victims)
    window = rng.uniform(180, 480)

    steps: list[Step] = []
    for offset, victim in zip(spread(rng, n_victims, window), victims):
        amount = round(rng.uniform(1_500, 15_000), 2)
        steps.append((offset, lambda ts, v=victim, a=amount:
                      f.build(payer=v, payee_vpa=mule, amount=a, ts=ts, label=NAME)))

    # Cash-out: the mule moves the money on shortly after.
    home = rng.choice(victims).home
    for k in range(2):
        amount = round(rng.uniform(20_000, 60_000), 2)
        steps.append((window + 30 + 20 * k, lambda ts, a=amount:
                      f.build(payer=None, payer_vpa=mule, payee_vpa=cashout, amount=a, ts=ts,
                              device=mule_device, location=(home.lat, home.lon), city=home.name,
                              ip=f"103.{rng.randint(1, 254)}.{rng.randint(1, 254)}.{rng.randint(2, 254)}",
                              bank_code="PYTM", label=NAME)))
    return steps
