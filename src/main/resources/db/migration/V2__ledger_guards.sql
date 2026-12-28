-- Deferred to commit, because an entry is only balanced once its last line is in.
CREATE FUNCTION check_entry_balanced() RETURNS trigger AS $$
DECLARE
    entry BIGINT := CASE WHEN TG_TABLE_NAME = 'journal_entries' THEN to_jsonb(NEW) ->> 'id'
                         ELSE to_jsonb(NEW) ->> 'entry_id' END;
    debits  NUMERIC;
    credits NUMERIC;
BEGIN
    SELECT COALESCE(SUM(amount_cents) FILTER (WHERE direction = 'DEBIT'), 0),
           COALESCE(SUM(amount_cents) FILTER (WHERE direction = 'CREDIT'), 0)
    INTO debits, credits
    FROM journal_lines
    WHERE entry_id = entry;

    IF debits <> credits OR debits = 0 THEN
        RAISE EXCEPTION 'journal entry % is not balanced: debits %, credits %', entry, debits, credits
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER journal_entries_balanced
    AFTER INSERT ON journal_entries
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION check_entry_balanced();

CREATE CONSTRAINT TRIGGER journal_lines_balanced
    AFTER INSERT ON journal_lines
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION check_entry_balanced();

CREATE FUNCTION reject_change() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION '% is append-only, post a reversing entry instead', TG_TABLE_NAME;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER journal_entries_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON journal_entries
    FOR EACH STATEMENT EXECUTE FUNCTION reject_change();

CREATE TRIGGER journal_lines_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON journal_lines
    FOR EACH STATEMENT EXECUTE FUNCTION reject_change();
