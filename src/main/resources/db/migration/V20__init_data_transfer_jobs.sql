CREATE TABLE admin_data_transfer_job (
    id uuid PRIMARY KEY,
    direction text NOT NULL CHECK (direction IN ('EXPORT', 'IMPORT')),
    dataset text NOT NULL CHECK (btrim(dataset) <> ''),
    format text NOT NULL CHECK (format IN ('CSV', 'XLSX')),
    status text NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'RUNNING', 'SUCCEEDED', 'FAILED', 'CANCELLED')),
    params_json jsonb NOT NULL CHECK (jsonb_typeof(params_json) = 'object'),
    total_rows bigint CHECK (total_rows >= 0),
    processed_rows bigint NOT NULL DEFAULT 0 CHECK (processed_rows >= 0),
    failed_rows bigint NOT NULL DEFAULT 0 CHECK (failed_rows BETWEEN 0 AND processed_rows),
    result_file_path text,
    error_file_path text,
    file_size_bytes bigint NOT NULL DEFAULT 0 CHECK (file_size_bytes >= 0),
    duration_ms bigint CHECK (duration_ms >= 0),
    created_by uuid NOT NULL,
    trace_id text NOT NULL,
    error_message text,
    started_at timestamptz,
    finished_at timestamptz,
    created_at timestamptz NOT NULL,
    version bigint NOT NULL DEFAULT 0,
    CHECK ((status IN ('SUCCEEDED', 'FAILED', 'CANCELLED')) = (finished_at IS NOT NULL)),
    CHECK (status <> 'SUCCEEDED' OR (total_rows IS NOT NULL AND total_rows = processed_rows)),
    CHECK (result_file_path IS NULL OR (direction = 'EXPORT' AND status = 'SUCCEEDED')),
    CHECK (error_file_path IS NULL OR (direction = 'IMPORT' AND status = 'SUCCEEDED' AND failed_rows > 0))
);

CREATE INDEX transfer_job_created_idx ON admin_data_transfer_job (created_at DESC, id DESC);
CREATE INDEX transfer_job_status_idx ON admin_data_transfer_job (status, created_at DESC, id DESC);
CREATE INDEX transfer_job_creator_idx ON admin_data_transfer_job (created_by, created_at DESC, id DESC);
CREATE INDEX transfer_job_pending_idx ON admin_data_transfer_job (direction, created_at, id) WHERE status = 'PENDING';
CREATE INDEX transfer_job_expiry_idx ON admin_data_transfer_job (finished_at)
    WHERE result_file_path IS NOT NULL OR error_file_path IS NOT NULL;
CREATE INDEX user_account_created_id_idx ON user_account (created_at DESC, id DESC);
