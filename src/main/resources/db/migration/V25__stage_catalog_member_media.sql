-- 仅未认领的私有原件有暂存记录。绑定时删除该行并复用 UUID，文件不跨目录移动。
CREATE TABLE catalog_staged_member_media (
    id uuid PRIMARY KEY,
    created_by uuid NOT NULL,
    media_type text NOT NULL CHECK (media_type IN ('IMAGE', 'VIDEO')),
    sha256 text NOT NULL CHECK (sha256 ~ '^[a-f0-9]{64}$'),
    expires_at timestamptz NOT NULL
);
CREATE INDEX catalog_staged_member_expiry_idx ON catalog_staged_member_media (expires_at, id);
