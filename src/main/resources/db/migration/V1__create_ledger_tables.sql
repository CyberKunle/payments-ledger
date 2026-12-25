CREATE TABLE accounts (
    id UUID PRIMARY KEY,
    owner_name VARCHAR(100) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    balance_minor BIGINT NOT NULL DEFAULT 0,
    is_system BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT customer_balance_not_negative
    CHECK (is_system OR balance_minor >= 0)
);

CREATE TABLE transfers (
    id UUID PRIMARY KEY,
    from_account_id UUID NOT NULL,
    to_account_id UUID NOT NULL,
    amount_minor BIGINT NOT NULL CHECK(amount_minor > 0),
    currency VARCHAR(3) NOT NULL,
    idempotency_key VARCHAR(100) NOT NULL UNIQUE,
    request_hash VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_from_accounts
    FOREIGN KEY (from_account_id)
    REFERENCES accounts(id),
    CONSTRAINT fk_to_accounts
    FOREIGN KEY (to_account_id)
    REFERENCES accounts(id),
    CONSTRAINT from_account_to CHECK (to_account_id != from_account_id)
);

CREATE TABLE ledger_entries (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL,
    transfer_id UUID NOT NULL,
    direction VARCHAR(10) NOT NULL CHECK (direction IN ('DEBIT', 'CREDIT')),
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_accounts
    FOREIGN KEY (account_id)
    REFERENCES accounts(id),
    CONSTRAINT fk_transfers
    FOREIGN KEY (transfer_id)
    REFERENCES transfers(id),
    CONSTRAINT one_entry_per_direction UNIQUE (transfer_id, direction)
);

CREATE INDEX idx_ledger_entries_account_created
    ON ledger_entries (account_id, created_at DESC);