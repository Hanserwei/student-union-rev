-- 两座城市的 A1 同号不同名，成都档案已经下架。待审与驳回行同时区分游客和匿名会员。
INSERT INTO user_account (id, username, display_name, invite_code, status)
VALUES ('50000000-0000-0000-0000-000000000001', 'report-author', '作者', 'RPT', 'ACTIVE');

INSERT INTO report (id, city_code, listing_id, author_user_id, anonymous, experience_text, value_rating,
                    recommendation_rating, age_bracket, evidence_count, has_verified_evidence, pinned,
                    review_status, compliance_status, rejection_reason, authorized_media_bonus,
                    verified_at, public_verifier_label, published_at, created_at)
SELECT t.id::uuid, l.city_code, l.id, CASE WHEN t.member THEN '50000000-0000-0000-0000-000000000001'::uuid END,
       true, '本次场地指引完整，工作人员讲解清晰。', 4, 5, '25-34', t.evidence, t.verified, t.verified,
       t.review, t.compliance, t.feedback, t.verified,
       CASE WHEN t.verified THEN timestamptz '2026-03-03T15:00:00Z' END,
       CASE WHEN t.verified THEN '资料核验组' END,
       CASE WHEN t.verified THEN timestamptz '2026-03-04T00:00:00Z' END, timestamptz '2026-03-01T12:00:00Z'
FROM (VALUES
       ('60000000-0000-0000-0000-000000000001', 'cd', true, 0, false, 'REJECTED', 'PENDING', '授权资料不完整'),
       ('60000000-0000-0000-0000-000000000002', 'cd', false, 1, true, 'APPROVED', 'VERIFIED', NULL),
       ('60000000-0000-0000-0000-000000000003', 'cq', false, 1, false, 'PENDING_REVIEW', 'PENDING', NULL),
       ('60000000-0000-0000-0000-000000000004', 'cq', true, 0, false, 'APPROVED', 'REVOKED', NULL)
     ) AS t(id, city, member, evidence, verified, review, compliance, feedback)
JOIN listing l ON l.city_code=t.city AND l.display_code='A1';

UPDATE listing SET publish_status='UNPUBLISHED' WHERE city_code='cd' AND display_code='A1';

INSERT INTO report_review_event (id, report_id, reviewer_user_id, decision, compliance_verified,
                                 evidence_verified, occurred_at)
SELECT gen_random_uuid(), id, gen_random_uuid(), 'APPROVE', true, has_verified_evidence,
       CASE WHEN city_code='cd' THEN timestamptz '2026-03-04T00:00:00Z' ELSE timestamptz '2026-03-03T23:59:59Z' END
FROM report WHERE review_status='APPROVED';
