CREATE TABLE workflow_versions(id uuid PRIMARY KEY, tenant_id uuid NOT NULL,
 name text NOT NULL, version int NOT NULL, definition jsonb NOT NULL,
 published_at timestamptz DEFAULT now(), UNIQUE(tenant_id,name,version));
CREATE TABLE runs(id uuid PRIMARY KEY, tenant_id uuid NOT NULL,
 workflow_version_id uuid NOT NULL REFERENCES workflow_versions, status text NOT NULL,
 idem_key text NOT NULL, request_hash text NOT NULL, event_seq bigint DEFAULT 0,
 UNIQUE(tenant_id,idem_key));
CREATE TABLE task_runs(id uuid PRIMARY KEY, tenant_id uuid NOT NULL,
 run_id uuid NOT NULL REFERENCES runs, node_key text NOT NULL, status text NOT NULL,
 remaining_deps int NOT NULL CHECK(remaining_deps>=0), fencing_token bigint DEFAULT 0,
 lease_owner uuid, lease_expires_at timestamptz, output_ref text, UNIQUE(run_id,node_key));
CREATE TABLE task_deps(parent_id uuid, child_id uuid, PRIMARY KEY(parent_id,child_id));
CREATE TABLE events(run_id uuid, seq bigint, type text, payload jsonb,
 at timestamptz DEFAULT now(), PRIMARY KEY(run_id,seq));
CREATE TABLE outbox(id bigserial PRIMARY KEY, run_id uuid, seq bigint, published_at timestamptz);
CREATE INDEX ready_idx ON task_runs(id) WHERE status='READY';
