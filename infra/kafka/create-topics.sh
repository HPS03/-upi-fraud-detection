#!/bin/bash
# Creates topics explicitly instead of relying on broker auto-creation.
# Auto-created topics get the broker default of 1 partition, which would cap
# consumer parallelism at one detector instance.
set -euo pipefail

BOOTSTRAP="${KAFKA_BOOTSTRAP_SERVERS:-kafka:9092}"
TOPICS_BIN=/opt/kafka/bin/kafka-topics.sh

create() {
  local name=$1 partitions=$2 retention_ms=$3
  "$TOPICS_BIN" --bootstrap-server "$BOOTSTRAP" --create --if-not-exists \
    --topic "$name" --partitions "$partitions" --replication-factor 1 \
    --config retention.ms="$retention_ms"
}

# Keyed by payerVpa, so one payer's transactions stay in order on one partition.
# 6 partitions = up to 6 detector consumers in one consumer group.
create upi-transactions     "${TXN_TOPIC_PARTITIONS:-6}" 86400000    # 1 day
create fraud-alerts         3                            604800000   # 7 days
# Dead-letter topic: messages the detector cannot parse or process after
# retries go here instead of blocking the partition (Phase 3).
create upi-transactions.DLT 1                            604800000   # 7 days

"$TOPICS_BIN" --bootstrap-server "$BOOTSTRAP" --list
