# ADR 0001: Double-entry ledger

## Context
Money movement must be correct under retries and concurrency, and auditable.

## Decision
Append-only double-entry ledger with a cached balance, invariants enforced by PostgreSQL,
and a treasury account as the only source of money.

## Rejected
- Single balance column: no history, errors cannot be traced.
- Event sourcing only: every balance read needs replay or projections; more than needed here.

## Consequences
- The cached balance must be reconciled with entries (tested).
- Corrections are reversing entries.
- Failed attempts are not stored under their idempotency key, so the key can be retried
  (unlike Stripe-style stored errors).
