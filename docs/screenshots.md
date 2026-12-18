# Analyst dashboard gallery

These screenshots come from simulated sessions. The counters and time windows vary across captures.

## Investigate a payment

Select an alert to compare the risk score with the rule hits, model explanation and recent payment history.

![Alert queue and transaction details in light mode](screenshots/alerts-light.png)

## Follow the money

The directed graph shows several payers sending money to the same account. Use it to investigate a possible mule account.

![Incoming payment links around a central account](screenshots/network-dark.png)

## Monitor activity

![Dark overview with throughput and alert trends](screenshots/overview-dark.png)

![Light overview showing transaction volume, risk levels and alerts by city](screenshots/overview-light.png)

## Evaluate the detector

![Evaluation view with per-rule and per-scenario metrics](screenshots/evaluation-dark.png)

See the [measurement notes](benchmarks.md) for how the project counts individual payments and incidents.

## Configure rules

![Administrator controls for rule weights and thresholds](screenshots/rules-dark.png)

## Inspect service health

![Grafana charts for throughput, alerts, latency and Kafka lag](screenshots/grafana.png)
