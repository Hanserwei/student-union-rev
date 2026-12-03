ALTER TABLE report ADD COLUMN weight_label text CHECK (char_length(weight_label) <= 80);
ALTER TABLE report ADD COLUMN authorized_media_bonus boolean NOT NULL DEFAULT false;
ALTER TABLE report_review_event ADD COLUMN authorized_media_bonus boolean NOT NULL DEFAULT false
    CHECK (decision = 'APPROVE' OR NOT authorized_media_bonus);

-- 附件排序表只能指向已被同一报告认领的资产，不能把一份材料挂到两篇报告上。
ALTER TABLE media_asset ADD CONSTRAINT media_asset_id_owner_unique UNIQUE(id, bound_owner_id);
ALTER TABLE report_evidence ADD CONSTRAINT report_evidence_bound_owner_fk
    FOREIGN KEY(media_asset_id, report_id) REFERENCES media_asset(id, bound_owner_id);

ALTER TABLE media_asset ADD COLUMN purged_at timestamptz;
CREATE INDEX media_asset_purge_due_idx ON media_asset(retention_expires_at, id)
    WHERE access_level = 'PRIVATE_REVIEW_EVIDENCE' AND purged_at IS NULL;
CREATE INDEX report_review_queue_idx ON report(city_code, created_at, id) WHERE review_status = 'PENDING_REVIEW';

-- 历史 READY 标记并不意味着已经存在新格式预览；重新排队后才允许读取。
UPDATE media_asset SET processing_status='PENDING'
WHERE access_level='PRIVATE_REVIEW_EVIDENCE' AND processing_status='READY' AND retention_expires_at>now();
INSERT INTO media_processing_job(id, asset_id, job_type, status, next_run_at, created_at, updated_at)
SELECT gen_random_uuid(), id, 'SANITIZE_AND_PROCESS', 'PENDING', now(), now(), now()
FROM media_asset WHERE access_level='PRIVATE_REVIEW_EVIDENCE' AND processing_status='PENDING' AND retention_expires_at>now()
ON CONFLICT (asset_id, job_type) DO UPDATE SET status='PENDING', attempts=0, next_run_at=now(), updated_at=now();

ALTER TABLE report ADD COLUMN verified_at timestamptz;
ALTER TABLE report ADD COLUMN public_verifier_label varchar(80)
    CHECK (public_verifier_label IS NULL OR (verified_at IS NOT NULL AND btrim(public_verifier_label) <> ''));
-- 只有历史审核记录能证明审核时间；旧记录未经额外同意，不能据审核员身份生成展示署名。
UPDATE report r SET verified_at = v.approved_at FROM (
    SELECT report_id, min(occurred_at) AS approved_at FROM report_review_event
    WHERE decision='APPROVE' GROUP BY report_id
) v WHERE v.report_id=r.id AND r.compliance_status='VERIFIED';
