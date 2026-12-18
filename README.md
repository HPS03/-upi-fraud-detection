# Real-Time UPI Fraud Detection

Investigate suspicious UPI-style payments as they arrive. The detector combines seven configurable rules with an Isolation Forest model. Analysts can inspect the reasons behind each alert, trace related payments and record a decision. All payments are simulated. The project has no connection to a live payment network.

[Quick start](#run-the-local-stack) · [Dashboard gallery](docs/screenshots.md) · [API guide](docs/api.md) · [Benchmark results](docs/benchmarks.md) · [Development](docs/development.md)

![Analyst queue with a selected alert, risk factors and payment history](docs/screenshots/alerts-dark.png)

## Run the local stack

Install Git, Python 3.11 or newer and Docker with Compose. Start Docker Desktop if you use Windows. The containers provide Java, Node.js and the database services.

```bash
git clone https://github.com/HPS03/-upi-fraud-detection.git upi-fraud-detection
cd upi-fraud-detection
python scripts/init_env.py
```

For a local demo, edit the generated `.env` and set `SPRING_PROFILES_ACTIVE=demo` before the first launch. Keep the generated secrets private. If you already have an environment file, compare it with [.env.example](.env.example) and keep the password for any existing database.

```bash
docker compose config --quiet
docker compose up -d --build
docker compose ps
```

The first build trains the model. The Kafka initialization container should exit successfully after creating the topics. Open the [dashboard](http://localhost:3000) once the detector is healthy.

| Local demo account | Password | Access |
| --- | --- | --- |
| analyst | analyst123 | Review alerts, explore the payment network and record decisions |
| admin | admin123 | All analyst actions plus rule configuration |

Use these accounts only on a disposable local database. The default profile creates no users. Disabling the demo profile does not delete previously seeded accounts.

**First investigation** — Open **Alerts**, select a high-risk payment and compare the triggered rules with the payer's history. Open **Mule network** to inspect related accounts. Mark the alert as fraud, safe or escalated to update the review queue.

For monitoring, open [Grafana](http://localhost:3001/d/upi-fraud/upi-fraud-detection) with the Grafana credentials from `.env` or inspect [Prometheus targets](http://localhost:9090/targets). Run `docker compose logs --tail=100 fraud-detector` if the dashboard cannot connect. Stop the stack with `docker compose down` to retain the data volumes.

## Architecture

```mermaid
flowchart TD
  S["Python simulator"] --> K["Kafka · upi-transactions"]
  K --> D["Spring Boot detector"]
  D <--> R["Redis sliding windows"]
  D <--> M["FastAPI · Isolation Forest"]
  D --> P["PostgreSQL · payments and alerts"]
  D --> A["Kafka · fraud-alerts"]
  D -->|STOMP| U["React dashboard"]
  U -->|REST| D
```

| Component | Responsibility |
| --- | --- |
| [Simulator](txn-simulator/) | Generates normal activity and labelled fraud scenarios, keyed by payer |
| [Detector](fraud-detector/) | Java 21 and Spring Boot process Kafka batches, update Redis windows and persist results through PostgreSQL |
| [Model](ml-service/) | FastAPI scores batches and estimates which features contributed most to an anomaly |
| [Dashboard](analyst-dashboard/) | React and TypeScript display alerts, analyst actions and role-based controls |
| [Monitoring](infra/) | Prometheus collects service metrics for a 15-panel Grafana dashboard |

### How an alert is scored

The detector adds the weights of matching rules to the model contribution, rounds the sum and caps it at 100. By default, a score of 40 raises an alert. The model contributes up to 40 points once a payer has three previous payments. If the model is unavailable, rules continue to operate.

For example, a sixth payment within 60 seconds triggers the default velocity rule. Its 45 points alone cross the alert threshold. Other rules check for large payments on new devices, impossible travel, multiple senders paying one account, overnight spikes, repeated amounts just below a limit and excessive collect requests.

See the [default settings](fraud-detector/src/main/resources/db/migration/V2__seed_rule_config.sql) and [scoring code](fraud-detector/src/main/java/com/upifraud/detector/scoring/RiskScorer.java).

## Historical simulation results

| Measurement | Recorded result |
| --- | ---: |
| Detector throughput at a target of 1,000 transactions/s | 959.7 transactions/s |
| WebSocket alert latency, median / 99th percentile | 155.1 ms / 347.0 ms |
| Transaction precision / recall | 87.50% / 46.81% |
| Incident groups with at least one alert | 213 of 228 (93.4%) |

The load test and detection evaluation used separate simulation runs. One alert can identify a burst even when earlier payments were missed. See [methodology and raw reports](docs/benchmarks.md) for the denominators, limitations and reproduction steps.

### Measure performance locally

Use the demo profile with default ports. Install the Python dependencies in a virtual environment. Stop the background simulator before testing so its traffic does not inflate the measurement. Wait for any queued transactions to finish processing.

```bash
python -m pip install -r load-test/requirements.txt
docker compose stop txn-simulator
python load-test/run_load_test.py --tps 1000 --duration 120
docker compose start txn-simulator
```

The requested rate is a target. The script records observed throughput, latency and available Kafka lag metrics under `load-test/results/`. The throughput interval includes a five-second drain period. Each run replaces local reports for the same target rate.
