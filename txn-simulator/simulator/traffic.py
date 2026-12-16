"""Normal (legitimate) traffic generation."""
from __future__ import annotations

import math
import random
import uuid
from datetime import datetime, timedelta, timezone

from .models import COLLECT, P2P, PAY, Transaction, iso_utc
from .population import MERCHANT_CATEGORIES, Population, User, new_device_id

IST = timezone(timedelta(hours=5, minutes=30))


class TxnFactory:
    """Builds Transaction objects and keeps the simulator's view of user history."""

    def __init__(self, population: Population, rng: random.Random):
        self.pop = population
        self.rng = rng

    def txn_id(self) -> str:
        # NOT drawn from the seeded RNG: the traffic is reproducible, but every
        # run gets fresh ids. Replaying old ids would be silently dropped by the
        # detector's idempotency check (txn_id is UNIQUE).
        return "TXN" + uuid.uuid4().hex[:20].upper()

    def build(self, *, payer: User | None, payer_vpa: str | None = None, payee_vpa: str, amount: float,
              ts: datetime, txn_type: str = PAY, category: str = P2P, device: str | None = None,
              location: tuple[float, float] | None = None, city: str | None = None, ip: str | None = None,
              bank_code: str | None = None, label: str | None = None) -> Transaction:
        if payer is not None:
            device = device or payer.devices[0]
            location = location or self.pop.location_for(payer)
            city = city or payer.home.name
            ip = ip or self.pop.ip_for(payer)
            bank_code = bank_code or payer.bank_code
            payer_vpa = payer.vpa
            if txn_type == PAY:
                payer.txn_count += 1
                payer.amount_sum += amount
        assert payer_vpa and device and location and city and ip and bank_code
        return Transaction(
            txnId=self.txn_id(),
            payerVpa=payer_vpa,
            payeeVpa=payee_vpa,
            amount=round(amount, 2),
            timestamp=iso_utc(ts),
            deviceId=device,
            ipAddress=ip,
            latitude=location[0],
            longitude=location[1],
            city=city,
            txnType=txn_type,
            merchantCategory=category,
            bankCode=bank_code,
            simulatedLabel=label,
        )


class NormalTraffic:
    """Legitimate behaviour: merchant payments, P2P transfers, friendly COLLECT requests."""

    def __init__(self, factory: TxnFactory):
        self.f = factory
        self.pop = factory.pop
        self.rng = factory.rng

    def _pick_user(self, ts: datetime) -> User:
        # Users are mostly active in their own waking hours. Rejection sampling
        # keeps night-time traffic low but not zero (some people do pay at 2 AM).
        hour = ts.astimezone(IST).hour
        user = self.pop.random_user()
        for _ in range(8):
            if user.is_active(hour) or self.rng.random() < 0.05:
                return user
            user = self.pop.random_user()
        return user

    def _device(self, user: User) -> str:
        r = self.rng.random()
        if r < 0.001:                      # a legitimately new phone
            dev = new_device_id(self.rng)
            user.devices.append(dev)
            return dev
        if len(user.devices) > 1 and r < 0.08:
            return self.rng.choice(user.devices[1:])
        return user.devices[0]

    def _lognormal(self, median: float, sigma: float) -> float:
        return math.exp(self.rng.gauss(math.log(median), sigma))

    def next(self, ts: datetime) -> Transaction:
        user = self._pick_user(ts)
        r = self.rng.random()

        if r < 0.70:   # merchant payment
            if self.rng.random() < 0.8:
                merchant = self.pop.merchants[self.rng.choice(user.favourite_merchants)]
            else:
                merchant = self.rng.choice(self.pop.merchants)
            median, sigma = MERCHANT_CATEGORIES[merchant.category]
            amount = min(self._lognormal(median * user.spend_factor, sigma), 60_000)
            return self.f.build(payer=user, payee_vpa=merchant.vpa, amount=max(amount, 10),
                                ts=ts, category=merchant.category, device=self._device(user))

        friend = self.pop.users[self.rng.choice(user.friends)]
        amount = self._lognormal(user.p2p_median, 0.6)
        if self.rng.random() < 0.5:
            amount = max(10, round(amount, -1))      # people like round P2P amounts
        amount = min(amount, 40_000)

        if r < 0.95:   # P2P transfer
            return self.f.build(payer=user, payee_vpa=friend.vpa, amount=amount, ts=ts,
                                device=self._device(user))

        # COLLECT: the friend (payee) requests money from the user (payer), e.g.
        # splitting a bill. Device/location/IP are the requester's.
        return self.f.build(payer=None, payer_vpa=user.vpa, payee_vpa=friend.vpa, amount=min(amount, 5_000),
                            ts=ts, txn_type=COLLECT, device=friend.devices[0],
                            location=self.pop.location_for(friend), city=friend.home.name,
                            ip=self.pop.ip_for(friend), bank_code=user.bank_code)
