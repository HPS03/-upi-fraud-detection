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

## Local data and credentials

Keep credentials in a local `.env` file and datasets under `data/`. Do not commit either to this public repository.
