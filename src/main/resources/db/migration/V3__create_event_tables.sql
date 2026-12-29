create table outbox_events (
    id UUID PRIMARY KEY,
    transfer_id UUID NOT NULL,
    event_type VARCHAR NOT NULL,
    payload TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ,
    CONSTRAINT fk_transfers
    FOREIGN KEY (transfer_id)
    REFERENCES transfers(id)
);

create table processed_events (
    event_id UUID PRIMARY KEY,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

create table daily_totals (
    day DATE,
    currency VARCHAR(3) NOT NULL,
    transfer_count BIGINT NOT NULL,
    total_minor BIGINT NOT NULL,
    PRIMARY KEY (day, currency)
);

CREATE INDEX idx_events_unsent
    ON outbox_events (created_at)
    WHERE published_at IS NULL;