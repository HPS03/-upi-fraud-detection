"""Scheduling: mixes normal traffic with fraud scenarios at a target TPS.

The engine is clock-agnostic. RealClock paces output in real time for Kafka;
VirtualClock jumps instantly, so tests can generate an hour of traffic in
milliseconds with exactly the same logic.
"""
from __future__ import annotations

import heapq
import itertools
import random
import time
from collections import Counter
from datetime import datetime, timedelta, timezone
from typing import Callable, Iterator

from .models import Transaction
from .population import Population
from .scenarios import SCENARIOS
from .scenarios.base import Builder
from .traffic import NormalTraffic, TxnFactory

class VirtualClock:
    def __init__(self, start: datetime | None = None):
        self._t = 0.0
        self._start = start or datetime.now(timezone.utc)

    def elapsed(self) -> float:
        return self._t

    def now(self) -> datetime:
        return self._start + timedelta(seconds=self._t)

    def sleep_until(self, elapsed: float) -> None:
        self._t = max(self._t, elapsed)


class RealClock:
    def __init__(self):
        self._t0 = time.monotonic()

    def elapsed(self) -> float:
        return time.monotonic() - self._t0

    def now(self) -> datetime:
        return datetime.now(timezone.utc)

    def sleep_until(self, elapsed: float) -> None:
        delay = elapsed - self.elapsed()
        if delay > 0:
            time.sleep(delay)


class Engine:
    def __init__(self, n_users: int, tps: float, fraud_rate: float, seed: int,
                 scenario_names: list[str] | None = None):
        self.rng = random.Random(seed)
        self.population = Population(n_users, self.rng)
        self.factory = TxnFactory(self.population, self.rng)
        self.normal = NormalTraffic(self.factory)
        self.tps = tps
        self.fraud_rate = fraud_rate
        self.scenarios = [SCENARIOS[n] for n in (scenario_names or list(SCENARIOS))]
        self._pending: list[tuple[float, int, Builder]] = []   # min-heap by due time
        self._seq = itertools.count()
        self.stats: Counter[str] = Counter()
        self._labelled_scheduled = 0

    def _maybe_start_scenario(self, elapsed: float, now: datetime) -> None:
        # Feedback control: start a scenario whenever the share of labelled txns
        # (sent + already scheduled) is below the target. Keeps the realised
        # fraud rate close to fraud_rate regardless of scenario sizes.
        total = self.stats["total"] + len(self._pending)
        if self.fraud_rate <= 0 or self._labelled_scheduled > self.fraud_rate * max(total, 1):
            return
        scenario = self.rng.choice(self.scenarios)
        steps = scenario.build(self.factory, now)
        for offset, builder in steps:
            heapq.heappush(self._pending, (elapsed + offset, next(self._seq), builder))
        self._labelled_scheduled += len(steps)
        if steps:
            self.stats[f"scenario:{scenario.NAME}"] += 1

    def run(self, clock, limit: int = 0, duration: float = 0.0) -> Iterator[Transaction]:
        """Yields transactions paced by `clock` until limit/duration is reached."""
        interval = 1.0 / self.tps
        n = 0
        while True:
            due = n * interval
            if (limit and n >= limit) or (duration and due >= duration):
                return
            clock.sleep_until(due)
            now = clock.now()
            if self._pending and self._pending[0][0] <= due:
                _, _, builder = heapq.heappop(self._pending)
                txn = builder(now)
            else:
                self._maybe_start_scenario(due, now)
                txn = self.normal.next(now)
            self.stats["total"] += 1
            if txn.simulatedLabel:
                self.stats["labelled"] += 1
                self.stats[f"label:{txn.simulatedLabel}"] += 1
            n += 1
            yield txn


def generate(n: int, *, users: int = 2000, tps: float = 100, fraud_rate: float = 0.02, seed: int = 42,
             scenarios: list[str] | None = None, start: datetime | None = None) -> list[Transaction]:
    """Convenience for tests and offline data generation: n txns on a virtual clock."""
    engine = Engine(users, tps, fraud_rate, seed, scenarios)
    return list(engine.run(VirtualClock(start), limit=n))
