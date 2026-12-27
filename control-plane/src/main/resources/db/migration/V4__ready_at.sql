ALTER TABLE task_runs ADD ready_at timestamptz NOT NULL DEFAULT now();
CREATE FUNCTION set_ready_at() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN NEW.ready_at := now(); RETURN NEW; END $$;
CREATE TRIGGER task_ready BEFORE UPDATE ON task_runs FOR EACH ROW
 WHEN (NEW.status='READY' AND OLD.status<>'READY') EXECUTE FUNCTION set_ready_at();
