CREATE TABLE accounts (
    id             UUID PRIMARY KEY,
    owner_id       UUID        NOT NULL,           -- identity user id (JWT "sub")
    kind           TEXT        NOT NULL CHECK (kind IN ('CUSTOMER', 'TREASURY')),
    currency       CHAR(3)     NOT NULL DEFAULT 'INR',
    balance_paise  BIGINT      NOT NULL DEFAULT 0,  -- cached; must equal SUM(ledger_entries)
    version        BIGINT      NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT no_customer_overdraft CHECK (kind = 'TREASURY' OR balance_paise >= 0)
);
CREATE INDEX accounts_owner_idx ON accounts (owner_id);

CREATE TABLE transfers (
    id               UUID PRIMARY KEY,
    idempotency_key  TEXT        NOT NULL UNIQUE,
    request_hash     TEXT        NOT NULL,          -- SHA-256 of from|to|amount
    from_account_id  UUID        NOT NULL REFERENCES accounts (id),
    to_account_id    UUID        NOT NULL REFERENCES accounts (id),
    amount_paise     BIGINT      NOT NULL CHECK (amount_paise > 0),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT distinct_accounts CHECK (from_account_id <> to_account_id)
);

CREATE TABLE ledger_entries (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transfer_id   UUID        NOT NULL REFERENCES transfers (id),
    account_id    UUID        NOT NULL REFERENCES accounts (id),
    amount_paise  BIGINT      NOT NULL CHECK (amount_paise <> 0),  -- negative = debit, positive = credit
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ledger_entries_account_idx  ON ledger_entries (account_id, id);
CREATE INDEX ledger_entries_transfer_idx ON ledger_entries (transfer_id);

-- Double-entry enforced by the database: at COMMIT, each transfer's entries must sum to zero.
CREATE FUNCTION assert_transfer_balanced() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF (SELECT COALESCE(SUM(amount_paise), 0)
          FROM ledger_entries WHERE transfer_id = NEW.transfer_id) <> 0 THEN
        RAISE EXCEPTION 'transfer % is unbalanced', NEW.transfer_id;
    END IF;
    RETURN NULL;
END $$;

CREATE CONSTRAINT TRIGGER ledger_entries_balanced
    AFTER INSERT ON ledger_entries
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION assert_transfer_balanced();

-- Append-only ledger: corrections are new reversing entries, never edits.
CREATE FUNCTION forbid_ledger_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'ledger_entries is append-only';
END $$;

CREATE TRIGGER ledger_entries_append_only
    BEFORE UPDATE OR DELETE ON ledger_entries
    FOR EACH ROW EXECUTE FUNCTION forbid_ledger_mutation();

CREATE TRIGGER ledger_entries_no_truncate
    BEFORE TRUNCATE ON ledger_entries
    FOR EACH STATEMENT EXECUTE FUNCTION forbid_ledger_mutation();

-- Treasury: the only account allowed to go negative. All money enters through it,
-- so SUM(balance_paise) over ALL accounts is always exactly 0.
INSERT INTO accounts (id, owner_id, kind)
VALUES ('00000000-0000-0000-0000-000000000001',
        '00000000-0000-0000-0000-000000000000', 'TREASURY');
