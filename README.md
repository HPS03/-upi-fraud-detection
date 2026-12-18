# Real-Time UPI Fraud Detection

This project simulates UPI payments and flags suspicious transactions for analyst review. It uses synthetic data and does not connect to a live payment network.

## Planned processing flow

1. A Python simulator publishes transactions to Kafka.
2. A Spring Boot service checks recent activity in Redis and applies fraud rules.
3. A FastAPI service scores unusual behaviour using an Isolation Forest model.
4. The detector stores alerts in PostgreSQL and sends them to a React dashboard over WebSocket.

## Try the transaction simulator

The [Python simulator](txn-simulator/) generates synthetic payments with seven labelled fraud scenarios. Run these commands from the repository root to print five transactions without starting Kafka.

```bash
cd txn-simulator
python -m pip install -r requirements-dev.txt
python -m simulator.main --dry-run --max-txns 5
python -m pytest -q
```

## Start the database layer

The [Spring Boot service](fraud-detector/) uses Java 21, Maven and PostgreSQL. Create an empty database named `upifraud` owned by a local role named `upifraud`. Set `POSTGRES_PASSWORD` in your shell to that role's password. You can override the defaults with `POSTGRES_HOST`, `POSTGRES_PORT`, `POSTGRES_DB` and `POSTGRES_USER`.

From the repository root, run the following commands.

```bash
cd fraud-detector
mvn spring-boot:run
```

Flyway creates six tables and loads seven fraud rule configurations. Hibernate validates the schema at startup. The service does not consume or score payments yet.

## Kafka and Redis setup

For local development, start Kafka and Redis alongside PostgreSQL. The detector defaults to Kafka on `localhost:29092` and Redis on `localhost:6379`. Override these with `KAFKA_BOOTSTRAP_SERVERS`, `REDIS_HOST` and `REDIS_PORT`. Set `CREATE_TOPICS=true` before starting the service to create the transaction, alert and dead-letter topics on a local broker.

The Redis window store tracks payment frequency, distinct payers, collect requests and repeated amounts near a limit. A Lua script checks transaction IDs so retries do not inflate counts. The Kafka listener will be connected when the scoring pipeline is available.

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

Check [model readiness](http://localhost:8000/health) for `model_loaded: true`, then try a request in the [interactive API docs](http://localhost:8000/docs). The service runs independently until the Spring Boot scoring pipeline is connected.

## Local data and credentials

Keep credentials in a local `.env` file and datasets under `data/`. Do not commit either to this public repository.
