# txn-simulator

Generates UPI-like transactions with labelled fraud scenarios and publishes
them to Kafka (`upi-transactions`, key = payerVpa).

```bash
pip install -r requirements-dev.txt
python -m simulator.main --dry-run --max-txns 5            # print JSON, no Kafka
python -m simulator.main --tps 200 --fraud-rate 0.03       # to localhost:29092
python -m simulator.main --mode paysim --paysim-path ../data/paysim.csv
pytest -q
```

| Env var | CLI | Default | Meaning |
|---|---|---|---|
| `SIM_TPS` | `--tps` | 50 | transactions per second |
| `SIM_FRAUD_RATE` | `--fraud-rate` | 0.02 | target share of labelled fraud txns |
| `SIM_USERS` | `--users` | 5000 | normal population size (keep TPS/users = 0.01, the rate the ML model was trained at) |
| `SIM_SEED` | `--seed` | 42 | RNG seed (same seed = same traffic) |
| `SIM_MODE` | `--mode` | synthetic | `synthetic` or `paysim` |
| `SIM_DURATION_SECONDS` / `SIM_MAX_TXNS` | `--duration` / `--max-txns` | 0 | stop conditions (0 = never) |

Each scenario's `NAME` equals the rule code it should trigger, which is how
`/api/evaluation` matches ground truth to detections. `simulatedLabel` is for
evaluation only and is never read by detection code.
