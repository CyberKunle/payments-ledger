-- Run after a load test. Every "problems" number should be 0.

SELECT count(*) AS transfers FROM transfers;

SELECT count(*) AS problems_unbalanced_transfers
FROM (
    SELECT t.id
    FROM transfers t
    LEFT JOIN ledger_entries e ON e.transfer_id = t.id
    GROUP BY t.id, t.amount_minor
    HAVING count(*) FILTER (WHERE e.direction = 'DEBIT' AND e.amount_minor = t.amount_minor) <> 1
        OR count(*) FILTER (WHERE e.direction = 'CREDIT' AND e.amount_minor = t.amount_minor) <> 1
) unbalanced;

SELECT count(*) AS problems_wrong_balances
FROM (
    SELECT a.id
    FROM accounts a
    LEFT JOIN ledger_entries e ON e.account_id = a.id
    GROUP BY a.id, a.balance_minor
    HAVING a.balance_minor <> COALESCE(SUM(
        CASE e.direction WHEN 'CREDIT' THEN e.amount_minor ELSE -e.amount_minor END), 0)
) wrong;

SELECT COALESCE(SUM(balance_minor), 0) AS problems_money_invented_or_lost FROM accounts;

SELECT (SELECT count(*) FROM transfers) - (SELECT count(DISTINCT transfer_id) FROM outbox_events)
    AS problems_transfers_without_event;

-- These two match once every event has been sent and counted
SELECT count(*) AS events_waiting FROM outbox_events WHERE published_at IS NULL;
SELECT (SELECT count(*) FROM transfers) AS transfers,
       (SELECT COALESCE(SUM(transfer_count), 0) FROM daily_totals) AS counted;
