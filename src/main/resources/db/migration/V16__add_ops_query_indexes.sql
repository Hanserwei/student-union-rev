CREATE INDEX media_access_audit_time_idx ON media_access_audit_log (occurred_at DESC, id DESC);
CREATE INDEX media_access_audit_report_time_idx ON media_access_audit_log (report_id, occurred_at DESC, id DESC)
    WHERE report_id IS NOT NULL;
CREATE INDEX media_access_audit_actor_time_idx ON media_access_audit_log (actor_user_id, occurred_at DESC, id DESC)
    WHERE actor_user_id IS NOT NULL;

CREATE INDEX media_asset_orphan_purge_idx ON media_asset (created_at, id)
    WHERE access_level = 'PRIVATE_REVIEW_EVIDENCE' AND bound_owner_id IS NULL AND purged_at IS NULL;
CREATE INDEX event_publication_incomplete_time_idx ON event_publication (publication_date, id)
    WHERE completion_date IS NULL;
