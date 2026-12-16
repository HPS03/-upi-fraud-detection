"""Kafka sink. The key is payerVpa so all of a payer's transactions land on one
partition, in order; per-payer rules (velocity, impossible travel) rely on it."""
from __future__ import annotations

import json
import sys
import time

from .models import Transaction


class KafkaSink:
    def __init__(self, bootstrap_servers: str, topic: str):
        from confluent_kafka import Producer   # imported lazily so --dry-run needs no librdkafka

        self.topic = topic
        self.errors = 0
        self.producer = Producer({
            "bootstrap.servers": bootstrap_servers,
            "client.id": "txn-simulator",
            # Idempotent producer: retries never create duplicates or reorder a partition.
            "enable.idempotence": True,
            "acks": "all",
            # Small batching window: ~5 ms of extra latency buys much higher throughput.
            "linger.ms": 5,
            "compression.type": "lz4",
        })

    def _on_delivery(self, err, _msg) -> None:
        if err is not None:
            self.errors += 1
            if self.errors <= 5:
                print(f"[txn-simulator] delivery failed: {err}", file=sys.stderr, flush=True)

    def send(self, txn: Transaction) -> None:
        txn.producedAtMs = int(time.time() * 1000)
        payload = json.dumps(txn.to_dict(), separators=(",", ":")).encode()
        while True:
            try:
                self.producer.produce(self.topic, key=txn.payerVpa.encode(), value=payload,
                                      on_delivery=self._on_delivery)
                break
            except BufferError:            # local queue full: let it drain, then retry
                self.producer.poll(0.05)
        self.producer.poll(0)

    def close(self) -> None:
        self.producer.flush(30)


class StdoutSink:
    def send(self, txn: Transaction) -> None:
        txn.producedAtMs = int(time.time() * 1000)
        print(json.dumps(txn.to_dict(), separators=(",", ":")), flush=False)

    def close(self) -> None:
        sys.stdout.flush()


def wait_for_kafka(bootstrap_servers: str, timeout_s: float = 120) -> None:
    from confluent_kafka.admin import AdminClient

    admin = AdminClient({"bootstrap.servers": bootstrap_servers})
    deadline = time.monotonic() + timeout_s
    while True:
        try:
            admin.list_topics(timeout=5)
            return
        except Exception as e:  # noqa: BLE001
            if time.monotonic() > deadline:
                raise RuntimeError(f"Kafka not reachable at {bootstrap_servers}") from e
            print("[txn-simulator] waiting for Kafka...", flush=True)
            time.sleep(2)
