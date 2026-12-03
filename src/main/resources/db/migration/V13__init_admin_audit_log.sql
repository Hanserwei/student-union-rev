CREATE TABLE admin_audit_log (
    id uuid PRIMARY KEY,
    actor_user_id uuid NOT NULL,
    actor_roles text[] NOT NULL,
    module text NOT NULL CHECK (btrim(module) <> ''),
    action text NOT NULL CHECK (btrim(action) <> ''),
    target_type text NOT NULL CHECK (btrim(target_type) <> ''),
    target_id text NOT NULL CHECK (btrim(target_id) <> ''),
    city_code varchar(16) CHECK (city_code IS NULL OR city_code ~ '^[a-z0-9]{1,16}$'),
    reason text,
    detail_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    trace_id text NOT NULL,
    occurred_at timestamptz NOT NULL
);

CREATE INDEX admin_audit_time_idx ON admin_audit_log(occurred_at DESC, id DESC);
CREATE INDEX admin_audit_target_idx ON admin_audit_log(target_type, target_id, occurred_at DESC, id DESC);
CREATE INDEX admin_audit_actor_idx ON admin_audit_log(actor_user_id, occurred_at DESC, id DESC);

-- 留存当时角色及目标，即使日后账号、站点或业务对象移除也能追溯决策。
CREATE FUNCTION reject_admin_audit_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'admin_audit_log is append-only' USING ERRCODE = '23514';
END;
$$;

CREATE TRIGGER admin_audit_append_only BEFORE UPDATE OR DELETE ON admin_audit_log
    FOR EACH ROW EXECUTE FUNCTION reject_admin_audit_mutation();
