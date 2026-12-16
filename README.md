# Real-Time UPI Fraud Detection

This project simulates UPI payments and flags suspicious transactions for analyst review. It uses synthetic data and does not connect to a live payment network.

## Planned processing flow

1. A Python simulator publishes transactions to Kafka.
2. A Spring Boot service checks recent activity in Redis and applies fraud rules.
3. A FastAPI service scores unusual behaviour using an Isolation Forest model.
4. The detector stores alerts in PostgreSQL and sends them to a React dashboard over WebSocket.

## Repository status

This first commit documents the architecture. The simulator, detection service, model and dashboard will follow in separate commits. The application is not runnable yet.

## Local data and credentials

Keep credentials in a local `.env` file and datasets under `data/`. Do not commit either to this public repository.
