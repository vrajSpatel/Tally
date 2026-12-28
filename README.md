# Tally

[![CI](https://github.com/vrajSpatel/Tally/actions/workflows/ci.yml/badge.svg)](https://github.com/vrajSpatel/Tally/actions/workflows/ci.yml)

A double-entry payments ledger API, like the core of a digital wallet or a card program. Built with Java 21, Spring Boot and PostgreSQL.

## What it does, in plain words

Imagine an app that holds money for its customers. Behind the scenes, something has to keep track of who has how much, and it can never be wrong. That is what Tally does. It has no screens of its own. It is the record keeper that other apps talk to.

Three things commonly go wrong in this kind of software:

| Problem | Everyday example | What Tally does |
| --- | --- | --- |
| Paying twice | You tap "Pay", the connection drops, and you tap again. | It recognises the second tap as the same payment and sends back the first receipt. |
| Spending the same money twice | You have $10 and two $10 purchases arrive in the same instant. | It handles them one after the other. One goes through and one is declined. |
| Money going missing | A balance is wrong and nobody can say why. | It writes down every movement permanently, and checks every night that it all adds up. |

The method is double-entry bookkeeping, which accountants have used for centuries. Money never just appears. Every movement is written down twice, once for where it came from and once for where it went, and the two sides must match. If Alice pays Bob $4, the record says "Alice's wallet: $4 out" and "Bob's wallet: $4 in".

Mistakes are not erased. As in a paper ledger, you add a new entry that undoes the old one, so the history stays complete.

It also supports holds, which is what a hotel or gas station does to your card: set money aside first, then take the final amount or let it go.

## Why I built it

Many student projects store a balance in a column and update it. Real ledgers store the entries and work the balance out from them. I wanted to learn how banks handle retries, double spending and auditing, and to have tests that prove it works.

## Results

| | |
| --- | --- |
| 50 threads spending from a wallet that can cover 10 payments | exactly 10 succeed, balance ends at 0 |
| Load test with 10,000 transfer attempts across 100 wallets | 673 per second, p95 latency 44 ms |
| Retried requests in the load test | 807 sent, 0 duplicate transfers |
| Negative wallets or unbalanced entries afterwards | 0 |
| Tests | 41 passing, 97.5% line coverage |

[METRICS.md](METRICS.md) has the commands and the machine behind these numbers.

## How it works

```mermaid
sequenceDiagram
    participant C as Client
    participant T as Tally
    participant DB as PostgreSQL
    C->>T: POST /transfers with an Idempotency-Key
    T->>DB: begin, save the key
    alt key was already used
        DB-->>T: stored response
        T-->>C: original result, or 409 if the body is different
    else new key
        T->>DB: lock the accounts in id order
        T->>T: check debits = credits, currency, available funds
        T->>DB: save entry and lines, update balances, store response
        DB->>DB: trigger checks the entry balances
        T->>DB: commit
        T-->>C: 201 Created
    end
```

```mermaid
erDiagram
    accounts ||--|| account_balances : "cached total"
    accounts ||--o{ journal_lines : "has"
    journal_entries ||--|{ journal_lines : "two or more"
    journal_entries |o--o| journal_entries : "reverses"
    accounts ||--o{ holds : "wallet"
    holds |o--o| journal_entries : "captured as"
    reconciliation_reports ||--o{ reconciliation_mismatches : "lists"
    accounts {
        bigint id
        text type "asset, liability, revenue, expense, equity"
        text currency "CAD or USD"
        boolean wallet "cannot go below zero"
    }
    journal_lines {
        bigint entry_id
        bigint account_id
        text direction "DEBIT or CREDIT"
        bigint amount_cents
    }
    account_balances {
        bigint balance_cents
        bigint held_cents
    }
```

## Run it

You need Docker.

```bash
git clone https://github.com/vrajSpatel/Tally.git
cd Tally
cp .env.example .env
docker compose up --build
```

On Windows you can double-click `run.bat` instead of the last two commands.

Then open http://localhost:8080/swagger-ui.html to see every endpoint and try it from the browser. If port 8080 is taken, change `APP_PORT` in `.env`.

## Try it

Amounts are in cents. A customer wallet is a liability, because it is money the company owes the customer. That is why a credit makes it go up and a debit makes it go down.

```bash
# a bank account and two customer wallets (ids 1, 2 and 3 on a fresh database)
curl localhost:8080/accounts -H 'Content-Type: application/json' -d '{"name":"Bank","type":"ASSET","currency":"CAD"}'
curl localhost:8080/accounts -H 'Content-Type: application/json' -d '{"name":"Alice","type":"LIABILITY","currency":"CAD","wallet":true}'
curl localhost:8080/accounts -H 'Content-Type: application/json' -d '{"name":"Bob","type":"LIABILITY","currency":"CAD","wallet":true}'

# Alice deposits $10
curl localhost:8080/transfers -H 'Content-Type: application/json' -H 'Idempotency-Key: deposit-1' \
  -d '{"description":"Deposit","lines":[{"accountId":1,"direction":"DEBIT","amountCents":1000},{"accountId":2,"direction":"CREDIT","amountCents":1000}]}'

# Alice pays Bob $4. Run it twice and she still pays once.
curl localhost:8080/transfers -H 'Content-Type: application/json' -H 'Idempotency-Key: lunch-1' \
  -d '{"description":"Lunch","lines":[{"accountId":2,"direction":"DEBIT","amountCents":400},{"accountId":3,"direction":"CREDIT","amountCents":400}]}'

curl localhost:8080/accounts/2/balance
```

## Endpoints

| | |
| --- | --- |
| `POST /accounts` | create an account |
| `GET /accounts/{id}` | account details |
| `GET /accounts/{id}/balance` | balance, held and available amounts |
| `GET /accounts/{id}/entries` | history, newest first, in pages |
| `POST /transfers` | post a balanced entry |
| `POST /transfers/{id}/reverse` | undo a transfer with an opposite entry |
| `POST /holds` | set money aside |
| `POST /holds/{id}/capture` | take all or part of a hold |
| `POST /holds/{id}/void` | release a hold |
| `POST /reconciliation` | check the books now (also runs nightly at 2:00) |
| `GET /reconciliation/latest` | result of the last check |

Transfers, reversals and hold requests need an `Idempotency-Key` header.

## Tests

```bash
./mvnw verify
```

This runs the tests against a real PostgreSQL started by Testcontainers (so Docker must be running), plus the format check. Without Docker, set `TEST_DB_URL`, `TEST_DB_USER` and `TEST_DB_PASSWORD` to point at an empty database. The user must be a superuser, because one test switches triggers off to plant bad data.

For the load test, start the app, install [k6](https://k6.io) and run `k6 run load/transfers.js`.

## Stack

Java 21, Spring Boot 3.5, Spring Data JDBC, PostgreSQL 17, Flyway, JUnit 5, AssertJ, Testcontainers, springdoc-openapi, Docker Compose, GitHub Actions, k6.

The design decisions and their trade-offs are in [INTERVIEW_NOTES.md](INTERVIEW_NOTES.md).

## What I would build next

- Login and permissions. Right now anyone who can reach the API can use it, so it is not ready for real money.
- Holds that expire by themselves after a few days
- Signed webhooks, sent through an outbox table so none are lost in a crash
- A small admin page for accounts, entries and reconciliation reports
