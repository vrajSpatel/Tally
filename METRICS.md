# Metrics

Measured on 2026-12-27 on a laptop: AMD Ryzen 7 7435HS, 16 GB RAM, Windows 11, Java 25 running Java 21 bytecode. PostgreSQL 17.12, the app and k6 all ran on this one machine, so a real deployment would behave differently.

## Tests

Command: `./mvnw verify` with `TEST_DB_URL` pointing at a local PostgreSQL

| | |
| --- | --- |
| Tests passing | 41 of 41 |
| Line coverage (JaCoCo) | 97.5% |
| Branch coverage (JaCoCo) | 96.3% |

`ConcurrencyTest`, part of the same run:

| | |
| --- | --- |
| 50 threads, wallet covers 10 payments | 10 posted, 40 declined, balance 0, reconciliation passed |
| 50 transfers in opposite directions between two wallets | 50 posted, no deadlocks |
| 20 simultaneous requests with one idempotency key | 1 transfer posted |

## Load test

Command: `k6 run -e BASE_URL=http://localhost:8090 load/transfers.js`

20 virtual users made 10,000 transfer attempts of random size across 100 wallets. One run, starting from an empty database.

| | |
| --- | --- |
| Transfer attempts per second | 673 |
| Transfer latency, median | 14.0 ms |
| Transfer latency, p95 | 43.8 ms |
| Transfer latency, p99 | 91.2 ms |
| Posted | 7,877 |
| Declined for insufficient funds | 2,123 |
| Retries sent with the same key | 807, all returned the original transfer |
| Unexpected responses | 0 |
| Negative wallets | 0 |
| Unbalanced entries | 0 of 7,977 checked by reconciliation (includes 100 opening deposits) |
