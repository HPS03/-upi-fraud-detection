"""Simulator configuration: environment variables first, CLI flags override them.

Env vars make the container configurable from docker-compose / .env, and CLI
flags make ad-hoc local runs easy (`python -m simulator.main --tps 1000`).
"""
from __future__ import annotations

import argparse
import os
from dataclasses import dataclass


def _env(name: str, default: str) -> str:
    return os.getenv(name, default)


@dataclass(frozen=True)
class SimulatorConfig:
    bootstrap_servers: str = "localhost:29092"
    topic: str = "upi-transactions"
    tps: float = 50.0
    fraud_rate: float = 0.02          # target fraction of txns that belong to a fraud scenario
    users: int = 5_000
    seed: int = 42
    mode: str = "synthetic"           # synthetic | paysim
    paysim_path: str = "data/paysim.csv"
    duration_seconds: float = 0.0     # 0 = run forever
    max_txns: int = 0                 # 0 = unlimited
    dry_run: bool = False             # print JSON to stdout instead of Kafka
    stats_every_seconds: float = 10.0


def load_config(argv: list[str] | None = None) -> SimulatorConfig:
    p = argparse.ArgumentParser(description="UPI transaction simulator with fraud injection")
    p.add_argument("--bootstrap-servers", default=_env("KAFKA_BOOTSTRAP_SERVERS", "localhost:29092"))
    p.add_argument("--topic", default=_env("KAFKA_TOPIC", "upi-transactions"))
    p.add_argument("--tps", type=float, default=float(_env("SIM_TPS", "50")))
    p.add_argument("--fraud-rate", type=float, default=float(_env("SIM_FRAUD_RATE", "0.02")))
    p.add_argument("--users", type=int, default=int(_env("SIM_USERS", "5000")))
    p.add_argument("--seed", type=int, default=int(_env("SIM_SEED", "42")))
    p.add_argument("--mode", choices=["synthetic", "paysim"], default=_env("SIM_MODE", "synthetic"))
    p.add_argument("--paysim-path", default=_env("SIM_PAYSIM_PATH", "data/paysim.csv"))
    p.add_argument("--duration", type=float, default=float(_env("SIM_DURATION_SECONDS", "0")),
                   help="stop after N seconds (0 = forever)")
    p.add_argument("--max-txns", type=int, default=int(_env("SIM_MAX_TXNS", "0")),
                   help="stop after N transactions (0 = unlimited)")
    p.add_argument("--dry-run", action="store_true", default=_env("SIM_DRY_RUN", "false").lower() == "true",
                   help="print transactions as JSON lines instead of sending to Kafka")
    a = p.parse_args(argv)

    if a.tps <= 0:
        p.error("--tps must be > 0")
    if not 0 <= a.fraud_rate <= 0.5:
        p.error("--fraud-rate must be between 0 and 0.5")
    if a.users < 100:
        p.error("--users must be >= 100")

    return SimulatorConfig(
        bootstrap_servers=a.bootstrap_servers,
        topic=a.topic,
        tps=a.tps,
        fraud_rate=a.fraud_rate,
        users=a.users,
        seed=a.seed,
        mode=a.mode,
        paysim_path=a.paysim_path,
        duration_seconds=a.duration,
        max_txns=a.max_txns,
        dry_run=a.dry_run,
    )
