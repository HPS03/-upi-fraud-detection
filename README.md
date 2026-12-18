# Real-Time UPI Fraud Detection

This project simulates UPI payments and flags suspicious transactions for analyst review. It uses synthetic data and does not connect to a live payment network.

## Run the local stack

From the repository root, use Python 3.11 or newer and Docker Compose. Run `python scripts/init_env.py` once to create a local `.env` with generated secrets. If you already have one, compare it with `.env.example`. Keep the database password unchanged when reusing an existing database.

For a disposable local demo, set `SPRING_PROFILES_ACTIVE=demo` in `.env` before the first start. This seeds the [demo accounts](fraud-detector/src/main/resources/db/demo/V3__seed_analyst_users.sql). The default profile does not create users.

```bash
docker compose config --quiet
docker compose up -d --build
docker compose ps
```

Open the [analyst dashboard](http://localhost:3000), [Prometheus targets](http://localhost:9090/targets) or [Grafana dashboard](http://localhost:3001/d/upi-fraud/upi-fraud-detection). Grafana uses the admin credentials from `.env`. Kafka topic initialization exits after creating the topics. To stop the stack and keep the data, run `docker compose down`.

### Measure performance locally

Use the demo profile with default ports. Install the Python dependencies in a virtual environment. Stop the background simulator before testing so its traffic does not inflate the measurement. Wait for any queued transactions to finish processing.

```bash
python -m pip install -r load-test/requirements.txt
docker compose stop txn-simulator
python load-test/run_load_test.py --tps 1000 --duration 120
docker compose start txn-simulator
```

The requested rate is a target. The script records observed throughput, latency and available Kafka lag metrics under `load-test/results/`. The throughput interval includes a five-second drain period. Each run replaces local reports for the same target rate.

## Processing flow

1. A Python simulator publishes transactions to Kafka.
2. A Spring Boot service checks recent activity in Redis and applies fraud rules.
3. A FastAPI service scores unusual behaviour using an Isolation Forest model.
4. The detector stores alerts in PostgreSQL and publishes them to Kafka and the WebSocket topic `/topic/alerts`. The React dashboard receives live alerts and status updates over WebSocket.

## Try the transaction simulator

The [Python simulator](txn-simulator/) generates synthetic payments with seven labelled fraud scenarios. Run these commands from the repository root to print five transactions without starting Kafka.

```bash
cd txn-simulator
python -m pip install -r requirements-dev.txt
python -m simulator.main --dry-run --max-txns 5
python -m pytest -q
```

## Start the detector

The [Spring Boot service](fraud-detector/) uses Java 21, Maven and PostgreSQL. Create an empty database named `upifraud` owned by a local role named `upifraud`. Set `POSTGRES_PASSWORD` in your shell to that role's password. You can override the defaults with `POSTGRES_HOST`, `POSTGRES_PORT`, `POSTGRES_DB` and `POSTGRES_USER`.

Start Kafka and Redis as described below. Set `JWT_SECRET` to a randomly generated secret of at least 32 bytes. The application has no default signing key. To run with rules alone, set `ML_ENABLED=false`. Otherwise start the FastAPI service first.

For an isolated local demo, set `SPRING_PROFILES_ACTIVE=demo` before starting the detector against a disposable database. This loads the [demo accounts](fraud-detector/src/main/resources/db/demo/V3__seed_analyst_users.sql). Use a separate database for any other environment. Turning off the profile does not remove accounts already created.

From the repository root, run the following commands.

```bash
cd fraud-detector
mvn spring-boot:run
```

Flyway creates six tables and loads seven fraud rule configurations. Hibernate validates the schema at startup. Check `GET /actuator/health` on port 8080. Run `mvn test` for unit tests or `mvn verify` with Docker running for the Testcontainers integration suite.

## Kafka and Redis setup

For local development, start Kafka and Redis alongside PostgreSQL. The detector defaults to Kafka on `localhost:29092` and Redis on `localhost:6379`. Override these with `KAFKA_BOOTSTRAP_SERVERS`, `REDIS_HOST` and `REDIS_PORT`. Set `CREATE_TOPICS=true` before starting the service to create the transaction, alert and dead-letter topics on a local broker.

The Redis window store tracks payment frequency, distinct payers, collect requests and repeated amounts near a limit. A Lua script checks transaction IDs so retries do not inflate counts. The Kafka listener consumes batches from `upi-transactions`. It sends invalid records to `upi-transactions.DLT` and publishes new alerts to `fraud-alerts`.

## Analyst API

Send a JSON object containing `username` and `password` to `POST /api/auth/login`. Use the returned JWT as a bearer token for subsequent requests.

| Request | Purpose |
| --- | --- |
| `GET /api/alerts` | Browse alerts |
| `GET /api/alerts/{id}` | Inspect an alert and its reasons |
| `POST /api/alerts/{id}/action` | Record an analyst decision |
| `GET /api/stats/overview` | Review transaction and alert counts |
| `GET /api/admin/rules` | Inspect rule settings as an administrator |

## Fraud rules

The [rule engine](fraud-detector/src/main/java/com/upifraud/detector/rules/) evaluates all enabled rules and returns each match with its reason. It checks for rapid payments, large payments from new devices, impossible travel, many senders paying one account, unusual overnight spending, repeated amounts just below a limit and excessive collect requests.

The detector refreshes its settings from PostgreSQL every 15 seconds by default. Each evaluation uses one snapshot of the settings. If one rule throws an exception, the engine logs the failure and continues checking the others.

Run `mvn test` from `fraud-detector/` to check the seven rules, rule engine and money calculations without starting Kafka, Redis or PostgreSQL.

## Try anomaly scoring

The [FastAPI service](ml-service/) trains an Isolation Forest on normal simulated payments. It scores individual transactions at `POST /score` and batches at `POST /score/batch`. Higher scores indicate more unusual behaviour. The score is not a probability of fraud.

From the repository root, build and run the service locally with Docker. The build trains the model, so it can take a few minutes.

```bash
docker build -f ml-service/Dockerfile -t upi-ml .
docker run --rm -p 127.0.0.1:8000:8000 upi-ml
```

Check [model readiness](http://localhost:8000/health) for `model_loaded: true`, then try a request in the [interactive API docs](http://localhost:8000/docs). The detector calls the batch scoring endpoint at `ML_SERVICE_URL` (default `http://localhost:8000`) and falls back to rules if scoring is unavailable.

## Run the analyst dashboard

Start the detector first. From the repository root, open a second terminal and run these commands with Node.js 22 or later.

```bash
cd analyst-dashboard
npm ci
npm run dev
```

Open [the dashboard](http://localhost:5173) and sign in with an analyst or administrator account. For an isolated local demo, use the demo profile and account instructions above. Vite forwards `/api` and `/ws` to `http://localhost:8080`. Set `VITE_BACKEND` before starting Vite if the detector runs elsewhere.

Use **Alerts** to filter the queue, inspect the reasons for a flag and record a decision. **Overview** shows trends, **Mule network** explores payment connections, and **Evaluation** compares detections with simulation labels. Administrators can also edit thresholds and weights under **Rules**.

Run `npm run build` in `analyst-dashboard/` to type-check the app and generate production assets in `dist/`.

## Local data and credentials

Keep credentials in a local `.env` file and datasets under `data/`. Do not commit either to this public repository.
