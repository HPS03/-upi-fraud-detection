"""Entry point: `python -m simulator.main [--tps 200 --fraud-rate 0.03 ...]`."""
from __future__ import annotations

import signal
import sys
import time

from .config import SimulatorConfig, load_config
from .engine import Engine, RealClock
from .paysim_replay import replay
from .producer import KafkaSink, StdoutSink, wait_for_kafka


def log(msg: str) -> None:
    print(f"[txn-simulator] {msg}", file=sys.stderr, flush=True)


def run(cfg: SimulatorConfig) -> None:
    if cfg.dry_run:
        sink = StdoutSink()
    else:
        wait_for_kafka(cfg.bootstrap_servers)
        sink = KafkaSink(cfg.bootstrap_servers, cfg.topic)

    stop = {"flag": False}
    signal.signal(signal.SIGTERM, lambda *_: stop.update(flag=True))
    signal.signal(signal.SIGINT, lambda *_: stop.update(flag=True))

    clock = RealClock()
    if cfg.mode == "paysim":
        log(f"replaying PaySim from {cfg.paysim_path} at {cfg.tps} TPS")
        stream, engine = replay(cfg.paysim_path, clock, cfg.tps, cfg.max_txns), None
    else:
        t0 = time.monotonic()
        engine = Engine(cfg.users, cfg.tps, cfg.fraud_rate, cfg.seed)
        log(f"population ready: {cfg.users} users, {len(engine.population.merchants)} merchants "
            f"({time.monotonic() - t0:.1f}s); target {cfg.tps} TPS, fraud rate {cfg.fraud_rate:.1%}")
        stream = engine.run(clock, limit=cfg.max_txns, duration=cfg.duration_seconds)

    sent, last_report, last_sent = 0, time.monotonic(), 0
    try:
        for txn in stream:
            if stop["flag"]:
                break
            sink.send(txn)
            sent += 1
            now = time.monotonic()
            if now - last_report >= cfg.stats_every_seconds:
                rate = (sent - last_sent) / (now - last_report)
                extra = ""
                if engine:
                    s = engine.stats
                    extra = f", labelled {s['labelled'] / max(s['total'], 1):.2%}"
                log(f"sent={sent} rate={rate:.0f}/s{extra}")
                last_report, last_sent = now, sent
    finally:
        sink.close()
        if engine:
            scen = {k.split(':', 1)[1]: v for k, v in engine.stats.items() if k.startswith("scenario:")}
            log(f"done: sent={sent}, labelled={engine.stats['labelled']}, scenarios={scen}")
        else:
            log(f"done: sent={sent}")


def main(argv: list[str] | None = None) -> None:
    run(load_config(argv))


if __name__ == "__main__":
    main()
