-- 到期时间只决定认领资格，失败重试不能延长暂存有效期。旧记录按原到期时间参与首轮清理。
ALTER TABLE catalog_staged_member_media
    ADD COLUMN cleanup_failures integer NOT NULL DEFAULT 0 CHECK (cleanup_failures >= 0),
    ADD COLUMN next_cleanup_at timestamptz CHECK (next_cleanup_at >= expires_at);

CREATE INDEX catalog_staged_member_cleanup_idx
    ON catalog_staged_member_media (COALESCE(next_cleanup_at, expires_at), id);
