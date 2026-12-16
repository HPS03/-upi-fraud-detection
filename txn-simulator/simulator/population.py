"""The normal user and merchant population.

Each user has stable habits, which is what makes fraud detectable at all:
  * a home city, and transactions happen near it
  * one or two devices that they keep using
  * a typical spend (log-normal, like real payment amounts)
  * active hours, so night-time activity is rare
  * favourite merchants and a small circle of friends for P2P transfers

All randomness comes from one seeded `random.Random`, so the same seed always
produces the same population and the same traffic (reproducible evaluation).
"""
from __future__ import annotations

import math
import random
import uuid
from dataclasses import dataclass, field

from faker import Faker

from .geo import City, jitter, pick_city
from .models import P2P

# VPA handle -> bank code (the bank behind the handle)
HANDLES: tuple[tuple[str, str], ...] = (
    ("okaxis", "UTIB"),
    ("oksbi", "SBIN"),
    ("okhdfcbank", "HDFC"),
    ("okicici", "ICIC"),
    ("ybl", "YESB"),
    ("paytm", "PYTM"),
    ("ibl", "ICIC"),
    ("axl", "UTIB"),
)

# category -> (median amount in INR, log-normal sigma)
MERCHANT_CATEGORIES: dict[str, tuple[float, float]] = {
    "GROCERY": (650, 0.6),
    "FOOD_DELIVERY": (420, 0.5),
    "ECOMMERCE": (1400, 0.9),
    "FUEL": (1200, 0.5),
    "UTILITIES": (1800, 0.6),
    "TELECOM": (450, 0.4),
    "TRAVEL": (3200, 0.8),
    "ENTERTAINMENT": (600, 0.6),
    "PHARMACY": (500, 0.6),
    "EDUCATION": (6000, 0.7),
}


@dataclass(slots=True)
class Merchant:
    vpa: str
    category: str
    bank_code: str


@dataclass(slots=True)
class User:
    vpa: str
    bank_code: str
    home: City
    devices: list[str]
    ip_prefix: str
    p2p_median: float          # typical P2P transfer size
    spend_factor: float        # multiplies merchant medians (income proxy)
    active_start: int          # IST hour, inclusive
    active_end: int            # IST hour, exclusive
    favourite_merchants: list[int]
    friends: list[int] = field(default_factory=list)
    txn_count: int = 0         # how many PAY txns this user has sent (simulator-side bookkeeping)
    amount_sum: float = 0.0

    @property
    def average_amount(self) -> float:
        return self.amount_sum / self.txn_count if self.txn_count else 0.0

    def is_active(self, ist_hour: int) -> bool:
        return self.active_start <= ist_hour < self.active_end


def new_device_id(rng: random.Random) -> str:
    return "dev-" + uuid.UUID(int=rng.getrandbits(128)).hex[:16]


def _slug(name: str) -> str:
    return "".join(ch for ch in name.lower() if ch.isalnum())[:14] or "user"


class Population:
    def __init__(self, n_users: int, rng: random.Random, n_merchants: int | None = None):
        self.rng = rng
        faker = Faker("en_IN")
        faker.seed_instance(rng.randrange(2**31))

        n_merchants = n_merchants or max(50, n_users // 40)
        self.merchants: list[Merchant] = []
        used: set[str] = set()
        for i in range(n_merchants):
            category = rng.choice(list(MERCHANT_CATEGORIES))
            handle, bank = rng.choice(HANDLES)
            vpa = self._unique(f"{_slug(faker.company())}.{category.lower()[:4]}{i}@{handle}", used)
            self.merchants.append(Merchant(vpa, category, bank))

        self.users: list[User] = []
        for i in range(n_users):
            handle, bank = rng.choice(HANDLES)
            vpa = self._unique(f"{_slug(faker.first_name())}.{_slug(faker.last_name())[:6]}{i}@{handle}", used)
            devices = [new_device_id(rng)]
            if rng.random() < 0.25:          # some people use a second phone / tablet
                devices.append(new_device_id(rng))
            start = rng.choice([6, 7, 8, 9])
            end = rng.choice([22, 23, 24])
            self.users.append(User(
                vpa=vpa,
                bank_code=bank,
                home=pick_city(rng),
                devices=devices,
                ip_prefix=f"{rng.choice([49, 106, 117, 157, 182, 223])}.{rng.randint(1, 254)}.{rng.randint(0, 254)}",
                p2p_median=round(math.exp(rng.gauss(math.log(800), 0.7)), 0),
                spend_factor=math.exp(rng.gauss(0, 0.35)),
                active_start=start,
                active_end=end,
                favourite_merchants=rng.sample(range(n_merchants), k=min(6, n_merchants)),
            ))

        # Friend circles: 3-10 friends each, symmetric enough for P2P and COLLECT.
        for idx, user in enumerate(self.users):
            k = rng.randint(3, 10)
            user.friends = [j for j in rng.sample(range(n_users), k=k + 1) if j != idx][:k]

    @staticmethod
    def _unique(vpa: str, used: set[str]) -> str:
        base, n = vpa, 1
        while vpa in used:
            local, handle = base.split("@")
            vpa = f"{local}{n}@{handle}"
            n += 1
        used.add(vpa)
        return vpa

    def random_user(self) -> User:
        return self.rng.choice(self.users)

    def user_with_history(self, min_txns: int = 5, tries: int = 50) -> User | None:
        """A user with enough history for 'deviation from normal' scenarios."""
        for _ in range(tries):
            u = self.rng.choice(self.users)
            if u.txn_count >= min_txns:
                return u
        return None

    def ip_for(self, user: User) -> str:
        return f"{user.ip_prefix}.{self.rng.randint(2, 254)}"

    def location_for(self, user: User) -> tuple[float, float]:
        return jitter(self.rng, user.home)

    @staticmethod
    def p2p_category() -> str:
        return P2P
