-- 使用与 seed 完全独立的样本，故意令若干档案具有相同价格和发布时间。
INSERT INTO city(code, name, site_domain, enabled) VALUES
    ('cd', '成都', 'cd.example.org', true),
    ('cq', '重庆', 'cq.example.org', true),
    ('off', '停用站点', 'off.example.org', false);
INSERT INTO district(id, city_code, code, name) VALUES
    ('10000000-0000-0000-0000-000000000001', 'cd', 'jj', '锦江区'),
    ('10000000-0000-0000-0000-000000000002', 'cd', 'wh', '武侯区'),
    ('10000000-0000-0000-0000-000000000003', 'cq', 'jb', '江北区');

INSERT INTO listing(id, city_code, display_code, district_id, stage_name, landmark, availability_status, age,
                    publish_status, compliance_status, compliance_verified_at, compliance_verified_by,
                    published_at, min_price_amount)
SELECT ('20000000-0000-0000-0000-' || lpad(t.n::text, 12, '0'))::uuid, d.city_code, t.code,
       d.id, t.stage_name, t.landmark, t.status, 28, t.publication, t.compliance,
       CASE WHEN t.compliance = 'VERIFIED' THEN timestamptz '2026-01-01 00:00Z' END,
       CASE WHEN t.compliance = 'VERIFIED' THEN 'fixture-reviewer' END,
       CASE WHEN t.publication = 'PUBLISHED' THEN timestamptz '2026-02-01 12:00Z' END, t.price
FROM (VALUES
    (1, 'jj', 'A1', '青竹', '河畔', 'OPEN', 'PUBLISHED', 'VERIFIED', 120),
    (2, 'jj', 'A10', '平安', '河畔', 'OPEN', 'PUBLISHED', 'VERIFIED', 120),
    (3, 'jj', 'C3', 'A1摄影', '公园', 'RESTING', 'PUBLISHED', 'VERIFIED', NULL),
    (4, 'wh', 'D4', '林间', '广场', 'OPEN', 'PUBLISHED', 'VERIFIED', 300),
    (5, 'jj', 'E5', '河风', '河畔', 'OPEN', 'PUBLISHED', 'VERIFIED', 80),
    (6, 'jj', 'H-P', '隐藏', '河畔', 'OPEN', 'DRAFT', 'PENDING', NULL),
    (7, 'jj', 'H-U', '隐藏', '河畔', 'OPEN', 'UNPUBLISHED', 'VERIFIED', NULL),
    (8, 'jj', 'H-R', '隐藏', '河畔', 'OPEN', 'UNPUBLISHED', 'REVOKED', NULL),
    (9, 'jb', 'A1', '异城同号', '广场', 'RESTING', 'PUBLISHED', 'VERIFIED', NULL)
) AS t(n, district, code, stage_name, landmark, status, publication, compliance, price)
JOIN district d ON d.code = t.district;

INSERT INTO tag_group(code, name) VALUES ('g1', '分组一'), ('g2', '分组二'), ('g3', '分组三');
INSERT INTO tag(id, group_id, code, name, quick_filter)
SELECT ('30000000-0000-0000-0000-' || lpad(t.n::text, 12, '0'))::uuid, g.id, t.code, t.code, t.quick
FROM (VALUES (1, 'a', 'g1', false), (2, 'b', 'g1', false), (3, 'c', 'g2', false),
             (4, 'quick', 'g3', true)) AS t(n, code, grp, quick) JOIN tag_group g ON g.code = t.grp;

INSERT INTO listing_tag(listing_id, tag_id)
SELECT l.id, t.id FROM (VALUES
    ('A1','a'), ('A1','c'), ('A1','quick'), ('A10','b'), ('A10','c'), ('A10','quick'),
    ('C3','a'), ('C3','quick'), ('D4','b'), ('D4','c'), ('D4','quick'), ('E5','a'), ('E5','c'),
    ('H-U','c'), ('H-P','c'), ('H-R','c')
) pairs(code, tag) JOIN listing l ON l.display_code = pairs.code AND l.city_code = 'cd'
JOIN tag t ON t.code = pairs.tag;

INSERT INTO listing_media(listing_id, access_level, media_type, url, sort_order, private_thumbnail)
SELECT l.id, x.level, 'IMAGE', x.url, x.ordering, x.private_thumbnail
FROM (VALUES ('PUBLIC', 'https://media.example.org/public', 2, false),
             ('MEMBER_ONLY', NULL, 0, true)) AS x(level,url,ordering,private_thumbnail)
CROSS JOIN listing l WHERE l.city_code = 'cd' AND l.display_code IN ('A1','H-P','H-U','H-R');

INSERT INTO listing_code_alias(city_code, alias_code, listing_id)
SELECT 'cd', 'old-' || l.display_code, l.id FROM listing l WHERE l.city_code = 'cd';

INSERT INTO collection(city_code, slug, title, rule_mode, publish_status)
VALUES ('cd','mixed','混合专区','HYBRID','PUBLISHED');
INSERT INTO collection_tag(collection_id, tag_id)
SELECT c.id, t.id FROM collection c CROSS JOIN tag t WHERE t.code = 'c';
INSERT INTO collection_listing(city_code, collection_id, listing_id, sort_order)
SELECT l.city_code, c.id, l.id, 1 FROM listing l JOIN collection c ON c.city_code = l.city_code
WHERE l.display_code IN ('A1','C3','H-P','H-U','H-R');
