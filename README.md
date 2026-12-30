# Payments ledger

[![Tests](https://github.com/CyberKunle/payments-ledger/actions/workflows/tests.yml/badge.svg)](https://github.com/CyberKunle/payments-ledger/actions/workflows/tests.yml)

This is a Java service to transfer money between accounts. No money is lost, duplicated or invented.

- **Each transfer is balanced.** It creates a debit and a credit of equal value.
- **Retries are safe.** The same request sent twice only moves the money once, even if both requests are delivered at the same time.
- **The two accounts are always locked in the same order, whichever way the money is going.** This means that simultaneous transfers do not deadlock.
- **Events are not lost when Kafka is down.** They are stored in the database and sent when Kafka is back online.

Built with Java 21, Spring Boot, PostgreSQL, Kafka, Flyway and Testcontainers.

## Run it

You only need Docker.

```bash
git clone https://github.com/CyberKunle/payments-ledger.git
cd payments-ledger
docker compose up --build
```

The API is then at `http://localhost:8080`.

## Try it

Open an account:

```bash
curl -X POST localhost:8080/accounts \
  -H "Content-Type: application/json" \
  -d '{"ownerName": "Ada", "currency": "GBP"}'
```

Copy the `id` from the reply:

```bash
ACCOUNT=paste-the-id-here
```

Send it £10 from the built-in system account. Amounts are in pence:

```bash
curl -X POST localhost:8080/transfers \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: my-first-transfer" \
  -d '{"fromAccountId": "00000000-0000-0000-0000-000000000001", "toAccountId": "'$ACCOUNT'", "amountMinor": 1000, "currency": "GBP"}'
```

Run that same command again. You get the same transfer back, and the balance is still £10:

```bash
curl localhost:8080/accounts/$ACCOUNT
```

## How it works

```mermaid
flowchart LR
    client([Client]) -->|POST /transfers| app[Transfer service]
    subgraph db [PostgreSQL]
        ledger[(Accounts, transfers, entries)]
        outbox[(Outbox)]
        totals[(Daily totals)]
    end
    app -->|one transaction| ledger
    app -->|same transaction| outbox
    outbox -->|checked ten times a second| job[Sending job]
    job --> kafka[[Kafka]]
    kafka --> consumer[Totals consumer]
    consumer -->|skips repeats| totals
```

1. A transfer locks both accounts, checks the balance, then saves the new balances, the transfer, two ledger entries and an event. All of these must be saved or none of them will be saved.
2. The sending job runs up to ten times a second inside the app and sends all saved events to Kafka. It also marks them as sent in the outbox table.
3. The Kafka totals consumer adds each event to the daily total for that day. It keeps a list of events that have been added to the total so that a repeated event is not added twice.

## API

| Request | What it does | Errors |
|---|---|---|
| `POST /accounts` | Opens an account | 400 invalid details |
| `GET /accounts/{id}` | Returns an account and its balance | 404 not found |
| `GET /accounts/{id}/entries?page=0&size=20` | Lists entries, newest first | 400 invalid page or size, 404 not found |
| `POST /transfers` | Moves money. Needs an `Idempotency-Key` header | 400 invalid details or missing key, 404 unknown account, 409 key reused with different details, 422 not enough money or currencies differ |
| `GET /transfers/{id}` | Returns one transfer | 404 not found |

## Results

I load tested the transfers with 50 users sending requests at the same time for 30 seconds. Each test was run three times and these are the results of the middle run.

| Money sent from | Transfers per second | Slowest 5% (p95) | Failed |
|---|---|---|---|
| 100 different accounts | 3,437 | 32 ms | 0 |
| One account | 1,349 | 61 ms | 0 |

592,783 transfers were made in total. Afterwards I checked the database: every transfer had a matching debit and credit, every balance was correct and every event was counted once.

This was all run on one laptop (Apple M2, 8 GB of memory), so a real server would give different numbers.

To run it yourself, install [k6](https://k6.io), start the app and use:

```bash
k6 run -e FROM=spread load-test/transfers.js
k6 run -e FROM=system load-test/transfers.js
docker compose exec -T postgres psql -U myuser -d mydatabase < load-test/check.sql
```

## Trade-offs

- Both accounts are locked during a transfer, so two transfers can't both go through when there's only enough money for one. Transfers using the same account have to wait for each other, so one account was about 2.5 times slower in the load test.
- Before sending events to Kafka they are stored in the database. This means that if Kafka is down then money can still be transferred, however the daily totals may be slightly out of date.
- Entries are split into numbered pages. This is simple, but if a new entry arrives while someone is reading, they could see the same entry again on the next page. No money is affected, so I kept it simple. For a busier system I would ask for "entries older than the last one I saw" instead.

## Tests

The tests run against a real PostgreSQL and Kafka in containers. You need Java 21 and Docker.

```bash
./mvnw test
```

| What could go wrong | Test |
|---|---|
| Debits and credits don't match | `debitsEqualsCredits` |
| A balance doesn't match its entries | `checkLedgerEntry` |
| An account goes below zero | `notEnoughMoney` |
| 20 copies of one request arrive at once | `twentyCopiesAtOnce` |
| Transfers in opposite directions block each other | `transfersInBothDirections` |
| The same event arrives twice | `repeatedEventCountedOnce` |
| Kafka is unavailable | `transferWorksWhenKafkaIsStopped` |

## Not included

Logins, a front end, currency conversion and real bank connections. I left these out to focus on moving money correctly.
