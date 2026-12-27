ALTER TABLE task_runs ADD attempt_no int NOT NULL DEFAULT 0,
 ADD max_attempts int NOT NULL DEFAULT 3, ADD next_retry_at timestamptz;
CREATE TABLE attempts(task_id uuid, attempt_no int, worker_id uuid, token bigint,
 started_at timestamptz DEFAULT now(), ended_at timestamptz, outcome text, error text,
 PRIMARY KEY(task_id,attempt_no));
