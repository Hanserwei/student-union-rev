TRUNCATE city, admin_audit_log CASCADE;
INSERT INTO city (code, name, site_domain) VALUES ('cd', '成都', 'cd.example.org'), ('cq', '重庆', 'cq.example.org');
INSERT INTO district (id, city_code, code, name) VALUES ('00000000-0000-0000-0000-000000000010', 'cd', 'jj', '锦江');
INSERT INTO listing (id, city_code, district_id, display_code, stage_name, age, publish_status, compliance_status,
                     compliance_verified_at, compliance_verified_by, published_at, version)
VALUES ('00000000-0000-0000-0000-000000000020', 'cd', '00000000-0000-0000-0000-000000000010', 'A1', '花名',
        25, 'PUBLISHED', 'VERIFIED', '2026-01-01 00:00Z', '审核员', '2026-01-02 00:00Z', 7);
INSERT INTO listing_media (id, listing_id, access_level, media_type, url, sort_order, private_thumbnail) VALUES
    ('00000000-0000-0000-0000-000000000031', '00000000-0000-0000-0000-000000000020', 'MEMBER_ONLY', 'IMAGE', NULL, 8, true),
    ('00000000-0000-0000-0000-000000000032', '00000000-0000-0000-0000-000000000020', 'MEMBER_ONLY', 'VIDEO', NULL, 3, false),
    ('00000000-0000-0000-0000-000000000033', '00000000-0000-0000-0000-000000000020', 'PUBLIC', 'IMAGE', 'https://example.org/cover', 90, false);
