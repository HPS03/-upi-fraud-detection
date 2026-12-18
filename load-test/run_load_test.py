"""End-to-end load test: txn produced -> alert received on the dashboard's WebSocket.

    pip install -r requirements.txt
    python run_load_test.py --tps 1000 --duration 120

What it does:
 1. Logs in as the analyst and opens the SAME STOMP WebSocket the React
    dashboard uses (/ws via nginx), subscribed to /topic/alerts.
 2. Starts the simulator in a separate process at --tps (so producing and
    measuring don't compete for one Python GIL).
 3. For every alert received: latency = receive time - producedAtMs (the
    simulator stamps producedAtMs right before handing the txn to Kafka;
    both run on this machine, so it is one clock).
 4. Also reads the detector's Prometheus histogram for ALL transactions
    (produced -> scored and committed), and checks consumer lag at the end.
 5. Writes results/load-test-<tps>tps.json and .md.
"""
from __future__ import annotations

import argparse
import asyncio
import json
import math
import os
import statistics
import subprocess
import sys
import time
import urllib.request
from pathlib import Path

import websockets

ROOT = Path(__file__).resolve().parent


def http_json(url: str, data: dict | None = None, token: str | None = None):
    req = urllib.request.Request(url, data=json.dumps(data).encode() if data else None,
                                 headers={"Content-Type": "application/json", **({"Authorization": f"Bearer {token}"} if token else {})})
    with urllib.request.urlopen(req, timeout=10) as r:
        return json.loads(r.read())


def pctl(values: list[float], p: float) -> float:
    if not values:
        return float("nan")
    s = sorted(values)
    k = (len(s) - 1) * p
    lo, hi = int(k), min(int(k) + 1, len(s) - 1)
    return s[lo] + (s[hi] - s[lo]) * (k - lo)


def prometheus_histogram(metrics_url: str, name: str) -> dict[float, float]:
    text = urllib.request.urlopen(metrics_url, timeout=10).read().decode()
    buckets: dict[float, float] = {}
    for line in text.splitlines():
        if line.startswith(f"{name}_bucket{{"):
            le = line.split('le="')[1].split('"')[0]
            buckets[float("inf") if le == "+Inf" else float(le)] = float(line.rsplit(" ", 1)[1])
    return buckets


def hist_quantile(before: dict[float, float], after: dict[float, float], q: float) -> float:
    """Prometheus-style histogram_quantile over the delta between two scrapes (seconds)."""
    les = sorted(after)
    counts = [after[le] - before.get(le, 0) for le in les]
    total = counts[-1] if counts else 0
    if total <= 0:
        return float("nan")
    rank, prev_le, prev_c = q * total, 0.0, 0.0
    for le, c in zip(les, counts):
        if c >= rank:
            if le == float("inf"):
                return prev_le
            return prev_le + (le - prev_le) * ((rank - prev_c) / max(c - prev_c, 1e-9))
        prev_le, prev_c = le, c
    return les[-2]


def metric_value(metrics_url: str, prefix: str) -> float | None:
    text = urllib.request.urlopen(metrics_url, timeout=10).read().decode()
    values = [float(line.rsplit(" ", 1)[1]) for line in text.splitlines() if line.startswith(prefix)]
    if not values:
        return None
    return sum(values)


async def listen(ws_url: str, token: str, stop_at: float, latencies: list[float], counts: dict):
    connect = f"CONNECT\naccept-version:1.2\nhost:/\nAuthorization:Bearer {token}\nheart-beat:0,0\n\n\x00"
    async with websockets.connect(ws_url, max_size=None, open_timeout=10) as ws:
        await ws.send(connect)
        frame = await ws.recv()
        if not str(frame).startswith("CONNECTED"):
            raise RuntimeError(f"STOMP connect failed: {frame!r}")
        await ws.send("SUBSCRIBE\nid:sub-0\ndestination:/topic/alerts\n\n\x00")
        while time.time() < stop_at:
            try:
                raw = await asyncio.wait_for(ws.recv(), timeout=max(0.1, stop_at - time.time()))
            except asyncio.TimeoutError:
                break
            now_ms = time.time() * 1000
            for part in str(raw).split("\x00"):
                if not part.startswith("MESSAGE"):
                    continue
                body = json.loads(part.split("\n\n", 1)[1])
                counts["alerts"] += 1
                counts["levels"][body["riskLevel"]] = counts["levels"].get(body["riskLevel"], 0) + 1
                if body.get("producedAtMs"):
                    latencies.append(now_ms - body["producedAtMs"])


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--tps", type=float, default=1000)
    ap.add_argument("--duration", type=float, default=120)
    ap.add_argument("--fraud-rate", type=float, default=0.02)
    ap.add_argument("--users", type=int, default=100_000)
    ap.add_argument("--dashboard", default="http://localhost:3000", help="nginx origin serving /api and /ws")
    ap.add_argument("--detector", default="http://localhost:8080", help="for /actuator/prometheus")
    ap.add_argument("--bootstrap", default="localhost:29092")
    ap.add_argument("--warmup", type=float, default=15, help="seconds excluded from the latency stats")
    ap.add_argument("--seed", type=int, default=1234)
    a = ap.parse_args()

    if a.tps <= 0 or a.users <= 0 or not 0 <= a.warmup < a.duration or not 0 <= a.fraud_rate <= 1:
        ap.error("Use positive TPS and users, 0 <= warmup < duration, and a fraud rate from 0 to 1.")

    token = http_json(f"{a.dashboard}/api/auth/login", {"username": "analyst", "password": "analyst123"})["token"]
    metrics = f"{a.detector}/actuator/prometheus"
    ws_url = a.dashboard.replace("http", "ws") + "/ws"

    env = {**os.environ, "PYTHONPATH": str(ROOT.parent / "txn-simulator")}
    sim = subprocess.Popen([sys.executable, "-m", "simulator.main", "--tps", str(a.tps), "--duration", str(a.duration),
                            "--fraud-rate", str(a.fraud_rate), "--users", str(a.users), "--seed", str(a.seed),
                            "--bootstrap-servers", a.bootstrap], env=env, stderr=subprocess.PIPE, text=True)
    # Wait until the population is built and sending starts.
    for line in sim.stderr:
        print(line, end="")
        if "population ready" in line:
            break
    else:
        raise RuntimeError("Simulator exited before it was ready")
    t_start = time.time()
    processed_before = metric_value(metrics, "fraud_transactions_processed_total")

    latencies: list[float] = []
    counts = {"alerts": 0, "levels": {}}
    snapshot: dict[str, dict[float, float]] = {}

    async def run():
        # Warm-up: connect and drain without recording, then record for the rest of the run.
        await listen(ws_url, token, t_start + a.warmup, [], {"alerts": 0, "levels": {}})
        snapshot["before"] = prometheus_histogram(metrics, "fraud_e2e_latency_seconds")
        await listen(ws_url, token, t_start + a.duration + 5, latencies, counts)

    asyncio.run(run())
    hist_before = snapshot["before"]
    hist_after = prometheus_histogram(metrics, "fraud_e2e_latency_seconds")
    elapsed = time.time() - t_start
    processed_after = metric_value(metrics, "fraud_transactions_processed_total")
    if processed_before is None or processed_after is None or processed_after < processed_before:
        raise RuntimeError("Detector counter missing or reset during the run")
    processed = processed_after - processed_before
    lag = metric_value(metrics, "kafka_consumer_fetch_manager_records_lag_max{")
    lag_text = "unavailable" if lag is None else f"{lag:.0f} records"
    sim_tail = sim.stderr.read()
    if sim.wait(timeout=60) != 0:
        raise RuntimeError(f"Simulator failed: {sim_tail}")
    print(sim_tail)

    result = {
        "target_tps": a.tps,
        "seed": a.seed,
        "duration_s": a.duration,
        "detector_processed": int(processed),
        "detector_tps": round(processed / elapsed, 1),
        "alerts_received": counts["alerts"],
        "alerts_by_level": counts["levels"],
        "alert_latency_ms": {
            "samples": len(latencies),
            "p50": round(pctl(latencies, 0.50), 1), "p95": round(pctl(latencies, 0.95), 1),
            "p99": round(pctl(latencies, 0.99), 1), "max": round(max(latencies), 1) if latencies else None,
            "mean": round(statistics.fmean(latencies), 1) if latencies else None,
        },
        "all_txn_scored_latency_ms": {
            "p50": round(hist_quantile(hist_before, hist_after, 0.50) * 1000, 1),
            "p99": round(hist_quantile(hist_before, hist_after, 0.99) * 1000, 1),
        },
        "consumer_lag_at_end": lag,
        "simulator_summary": [l for l in sim_tail.splitlines() if "done" in l],
    }
    out = ROOT / "results" / f"load-test-{int(a.tps)}tps"
    out.parent.mkdir(exist_ok=True)
    # Missing samples are null in JSON, never the non-standard NaN literal.
    for section in ("alert_latency_ms", "all_txn_scored_latency_ms"):
        for key, value in result[section].items():
            if isinstance(value, float) and math.isnan(value):
                result[section][key] = None
    out.with_suffix(".json").write_text(json.dumps(result, indent=2, allow_nan=False))
    lat, allx = result["alert_latency_ms"], result["all_txn_scored_latency_ms"]
    out.with_suffix(".md").write_text(
        f"| Metric | Value |\n|---|---|\n"
        f"| Target / achieved detector throughput | {a.tps:.0f} / {result['detector_tps']} txn/s |\n"
        f"| Alerts received on WebSocket | {lat['samples']} |\n"
        f"| **Produced → alert on dashboard p50** | **{lat['p50']} ms** |\n"
        f"| **Produced → alert on dashboard p99** | **{lat['p99']} ms** |\n"
        f"| Produced → alert p95 / max | {lat['p95']} / {lat['max']} ms |\n"
        f"| Produced → scored & committed (all txns) p50 / p99 | {allx['p50']} / {allx['p99']} ms |\n"
        f"| Consumer lag at end | {lag_text} |\n")
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()
