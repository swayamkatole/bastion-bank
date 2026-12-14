DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ledger_app') THEN
    CREATE ROLE ledger_app LOGIN PASSWORD '${appPassword}';
  END IF;
END $$;
GRANT USAGE ON SCHEMA public TO ledger_app;
GRANT SELECT, INSERT ON accounts, transfers, ledger_entries TO ledger_app;
GRANT UPDATE (balance_paise, version) ON accounts TO ledger_app;
GRANT USAGE ON ALL SEQUENCES IN SCHEMA public TO ledger_app;
