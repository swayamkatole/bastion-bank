# Isolation demo: lost updates

At READ COMMITTED, transactions that read a balance and then write a computed value overwrite each other.
Fix: SELECT ... FOR UPDATE makes them take turns. Alternative: SERIALIZABLE, retrying failed transactions.
Test: IsolationDemoTest. Output from this run:

    DEMO with FOR UPDATE: 10 withdrawals of 100 from 1000 left 0
    DEMO without lock: 10 withdrawals of 100 from 1000 left 900
