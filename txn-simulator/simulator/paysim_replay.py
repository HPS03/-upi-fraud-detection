"""Replays the PaySim dataset (Kaggle: "Synthetic Financial Datasets For Fraud
Detection") mapped onto our UPI schema.

PaySim has no devices, locations or VPAs, so those are derived
deterministically from the account id (same account -> same device and city).
isFraud=1 rows get simulatedLabel="PAYSIM_FRAUD".
"""
from __future__ import annotations

import csv
import hashlib
from datetime import datetime, timezone
from typing import Iterator

from .geo import CITIES
from .models import P2P, PAY, Transaction, iso_utc

PAYSIM_TYPES = {"PAYMENT", "TRANSFER", "CASH_OUT", "DEBIT"}   # CASH_IN is a deposit, not a UPI payment


def _h(value: str) -> int:
    return int(hashlib.sha1(value.encode()).hexdigest()[:12], 16)


def map_row(row: dict, ts: datetime, index: int) -> Transaction | None:
    if row["type"] not in PAYSIM_TYPES:
        return None
    orig, dest = row["nameOrig"], row["nameDest"]
    city = CITIES[_h(orig) % len(CITIES)]
    category = "PAYSIM_MERCHANT" if dest.startswith("M") else P2P
    return Transaction(
        txnId=f"PS{index:010d}",
        payerVpa=f"{orig.lower()}@paysim",
        payeeVpa=f"{dest.lower()}@paysim",
        amount=round(float(row["amount"]), 2),
        timestamp=iso_utc(ts),
        deviceId=f"dev-ps{_h(orig) % 10**10:010d}",
        ipAddress=f"10.{_h(orig) % 250}.{_h(orig + 'x') % 250}.{_h(orig + 'y') % 250 + 2}",
        latitude=city.lat,
        longitude=city.lon,
        city=city.name,
        txnType=PAY,
        merchantCategory=category,
        bankCode="PSIM",
        simulatedLabel="PAYSIM_FRAUD" if row.get("isFraud") == "1" else None,
    )


def replay(path: str, clock, tps: float, limit: int = 0) -> Iterator[Transaction]:
    interval = 1.0 / tps
    n = 0
    with open(path, newline="") as fh:
        for i, row in enumerate(csv.DictReader(fh)):
            if limit and n >= limit:
                return
            clock.sleep_until(n * interval)
            txn = map_row(row, clock.now() if hasattr(clock, "now") else datetime.now(timezone.utc), i)
            if txn is None:
                continue
            n += 1
            yield txn
