CREATE TABLE media_asset (
    id uuid PRIMARY KEY,
    access_level text NOT NULL CHECK (access_level IN ('PUBLIC', 'MEMBER_ONLY', 'PRIVATE_REVIEW_EVIDENCE')),
    storage_scope text NOT NULL,
    object_key text NOT NULL,
    content_type text NOT NULL,
    size_bytes bigint NOT NULL CHECK (size_bytes > 0),
    sha256 char(64) NOT NULL CHECK (sha256 ~ '^[a-f0-9]{64}$'),
    width integer CHECK (width > 0),
    height integer CHECK (height > 0),
    processing_status text NOT NULL CHECK (processing_status IN ('PENDING', 'READY', 'FAILED')),
    uploader_user_id uuid,
    claim_token_hash char(64) CHECK (claim_token_hash ~ '^[a-f0-9]{64}$'),
    city_code varchar(16) CHECK (city_code ~ '^[a-z0-9]{1,16}$'),
    bound_owner_type text CHECK (bound_owner_type = 'REPORT'),
    bound_owner_id uuid,
    retention_expires_at timestamptz,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT now(),
    modified_by text NOT NULL DEFAULT 'system',
    UNIQUE (storage_scope, object_key),
    CHECK ((bound_owner_id IS NULL) = (bound_owner_type IS NULL)),
    CHECK ((access_level = 'PRIVATE_REVIEW_EVIDENCE') = (storage_scope = 'private-review-evidence')),
    CHECK (access_level <> 'PRIVATE_REVIEW_EVIDENCE' OR
        (city_code IS NOT NULL AND retention_expires_at IS NOT NULL
            AND ((claim_token_hash IS NULL) = (bound_owner_id IS NOT NULL))))
);
CREATE INDEX media_asset_owner_idx ON media_asset (bound_owner_type, bound_owner_id);
CREATE INDEX media_asset_processing_idx ON media_asset (processing_status, created_at);
CREATE INDEX media_asset_orphan_idx ON media_asset (bound_owner_id, created_at) WHERE bound_owner_id IS NULL;

CREATE TABLE media_processing_job (
    id uuid PRIMARY KEY,
    asset_id uuid NOT NULL REFERENCES media_asset(id),
    job_type text NOT NULL CHECK (job_type = 'SANITIZE_AND_PROCESS'),
    status text NOT NULL CHECK (status IN ('PENDING', 'PROCESSING', 'SUCCEEDED', 'FAILED')),
    attempts integer NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    max_attempts integer NOT NULL DEFAULT 3 CHECK (max_attempts > 0 AND attempts <= max_attempts),
    last_error text,
    next_run_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    UNIQUE (asset_id, job_type)
);
CREATE INDEX media_processing_job_next_idx ON media_processing_job (status, next_run_at);

-- 拒绝日志可记录未知资产或已清除的资产，所以审计引用与资产生命周期独立。
CREATE TABLE media_access_audit_log (
    id uuid PRIMARY KEY,
    asset_id uuid,
    report_id uuid,
    actor_user_id uuid,
    actor_roles text[] NOT NULL,
    city_code varchar(16),
    action text NOT NULL CHECK (action IN ('UPLOAD', 'BIND_REPORT', 'READ_METADATA', 'READ_CONTENT')),
    granted boolean NOT NULL,
    reason text NOT NULL,
    trace_id text NOT NULL,
    occurred_at timestamptz NOT NULL,
    CHECK (asset_id IS NOT NULL OR report_id IS NOT NULL)
);
CREATE INDEX media_access_audit_asset_idx ON media_access_audit_log (asset_id, occurred_at);
