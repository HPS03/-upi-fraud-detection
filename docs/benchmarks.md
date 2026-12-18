# Interpreting the simulation results

These are historical reports bundled with the project. They describe synthetic traffic. The dashboard screenshots show other snapshots, so their numbers can differ. The measurements have not been rerun against this revision.

## Throughput and latency

The [load report](results/load-test-1000tps.json) records 120,000 payments sent over 120 seconds at a target of 1,000 transactions per second. The detector processed 120,000 transactions at **959.7 transactions per second** over the measurement interval, which includes time for the queue to drain. The report lists zero consumer lag at the end.

| Measurement | Median | 99th percentile |
| --- | ---: | ---: |
| Produced to scored and committed | 144.1 ms | 350.5 ms |
| Produced to alert received over WebSocket | 155.1 ms | 347.0 ms |

The first row uses histogram estimates for all scored transactions. The second uses 507 alert samples and ends when the test client receives the message, before a browser renders it. The two rows cover different populations.

## Detection quality

The [transaction report](results/evaluation-result.json) covers 76,083 transactions, including 1,346 labelled as fraud. It is separate from the throughput run.

| Actual label | Alert raised | No alert |
| --- | ---: | ---: |
| Fraud | 630 | 716 |
| Normal | 90 | 74,647 |

Of the 720 flagged payments, 630 carried a fraud label (**87.5% precision**). Of 1,346 labelled payments, 630 raised an alert (**46.81% recall**). The reported F1 score was 0.6099.

The [incident report](results/incident-recall-result.txt) counts 213 of 228 groups with at least one alert (**93.4% incident recall**). For example, the velocity rule can fire on the sixth payment in a burst. That single alert can identify the group while the first five payments remain unflagged.

The [SQL query](incident-recall.sql) groups repeated activity by scenario and payer, requester or mule account. It uses transaction IDs for single-payment scenarios. Separate bursts involving the same account can merge because the query has no time boundary. An alert indicates detection, not a blocked transfer.

## Repeat the measurements

Follow the [local load-test instructions](../README.md#measure-performance-locally). Use a fresh demo database for a separate detection run. Fetch the authenticated [evaluation endpoint](api.md) and run the following from the repository root to evaluate the same database. Stop the simulator and let the queue drain first.

```bash
docker compose exec -T postgres psql -U upifraud -d upifraud < docs/incident-recall.sql
```

The command uses the default database name and user. In PowerShell, pipe the output of `Get-Content docs/incident-recall.sql` into the same command in place of input redirection.
