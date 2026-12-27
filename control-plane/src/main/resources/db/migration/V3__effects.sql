CREATE TABLE effects(effect_key text PRIMARY KEY, task_id uuid NOT NULL,
 request_hash text NOT NULL, state text NOT NULL);
CREATE TABLE fake_charges(id bigserial PRIMARY KEY, effect_key text NOT NULL);
