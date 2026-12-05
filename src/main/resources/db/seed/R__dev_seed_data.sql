-- 仅供 dev,seed 的独立联调库。主体、核验人、联系入口和素材地址均为虚构数据。
INSERT INTO city(code, name, site_domain, support_contact_url, sort_order) VALUES
    ('cd', '成都站', 'xueshenghui.org', 'https://support.example.org/cd', 1),
    ('cq', '重庆站', 'chongqing.xueshenghui.org', 'https://support.example.org/cq', 2)
ON CONFLICT DO NOTHING;

INSERT INTO district(id, city_code, code, name, sort_order) VALUES
    ('10000000-0000-0000-0000-000000000001', 'cd', 'jj', '锦江区', 1),
    ('10000000-0000-0000-0000-000000000002', 'cd', 'wh', '武侯区', 2),
    ('10000000-0000-0000-0000-000000000003', 'cd', 'gx', '高新区', 3),
    ('10000000-0000-0000-0000-000000000004', 'cq', 'yz', '渝中区', 1),
    ('10000000-0000-0000-0000-000000000005', 'cq', 'jb', '江北区', 2)
ON CONFLICT DO NOTHING;

INSERT INTO tag_group(code, name, multi_select, sort_order) VALUES
    ('age', '年龄', true, 1), ('hardware', '硬件', true, 2), ('software', '软件', true, 3),
    ('special', '特殊', true, 4), ('other', '其他', true, 5)
ON CONFLICT DO NOTHING;

INSERT INTO tag(group_id, code, name, description, support_note, quick_filter, sort_order)
SELECT g.id, t.code, t.name, t.description, t.support_note, t.quick_filter, t.sort_order
FROM (VALUES
    ('age', 'adult-25-34', '25–34 岁', '已核验的成年年龄段', NULL, false, 1),
    ('age', 'adult-35-plus', '35 岁及以上', '已核验的成年年龄段', NULL, false, 2),
    ('hardware', 'studio', '有工作室', '可在指定工作室体验', NULL, false, 1),
    ('software', 'guide', '讲解', '提供城市文化讲解', NULL, false, 1),
    ('special', 'real-shot', '有实拍', '已提供会员可查看的实拍素材', NULL, true, 1),
    ('special', 'low-price', '低价', '提供入门体验档位', NULL, true, 2),
    ('other', 'newcomer', '新人', '近期加入站点', '新人发布期可获展示扶持', true, 1)
) AS t(group_code, code, name, description, support_note, quick_filter, sort_order)
JOIN tag_group g ON g.code = t.group_code
ON CONFLICT DO NOTHING;

INSERT INTO listing(id, city_code, display_code, district_id, stage_name, age, landmark, profile_summary,
    service_description, availability_status, verified_badge, publish_status, compliance_status,
    compliance_verified_at, compliance_verified_by, published_at, min_price_amount)
SELECT t.id::uuid, d.city_code, t.display_code, d.id, t.stage_name, t.age, t.landmark, t.summary,
    t.service_description, t.availability, t.badge, t.publication, t.compliance,
    CASE WHEN t.compliance = 'VERIFIED' THEN now() - interval '8 days' END,
    CASE WHEN t.compliance = 'VERIFIED' THEN 'demo-review' END,
    CASE WHEN t.publication <> 'DRAFT' THEN now() - t.days_ago * interval '1 day' END, t.price
FROM (VALUES
    ('20000000-0000-0000-0000-000000000001', 'cd', 'jj', 'CD-101', '青禾', 28, '合江亭', '城市摄影体验', '街景摄影，可选室内工作室', 'OPEN', true, 'PUBLISHED', 'VERIFIED', 1, 180),
    ('20000000-0000-0000-0000-000000000002', 'cd', 'wh', 'CD-102', '木棉', 36, '望江楼', '城市人文讲解', '半日文化漫步', 'RESTING', true, 'PUBLISHED', 'VERIFIED', 2, 120),
    ('20000000-0000-0000-0000-000000000003', 'cd', 'gx', 'CD-103', '南星', 31, '交子公园', '建筑摄影体验', '按季开放预约', 'OPEN', false, 'PUBLISHED', 'VERIFIED', 3, NULL),
    ('20000000-0000-0000-0000-000000000004', 'cd', 'jj', 'CD-PENDING', '待核验样例', 27, '合江亭', '仅供可见性校验', '', 'RESTING', false, 'DRAFT', 'PENDING', 4, NULL),
    ('20000000-0000-0000-0000-000000000005', 'cd', 'wh', 'CD-OFF', '已下架样例', 32, '望江楼', '仅供可见性校验', '', 'RESTING', false, 'UNPUBLISHED', 'VERIFIED', 5, NULL),
    ('20000000-0000-0000-0000-000000000006', 'cq', 'yz', 'CQ-201', '山茶', 29, '山城巷', '山城巷漫游', '街区历史讲解', 'OPEN', true, 'PUBLISHED', 'VERIFIED', 1, 160)
) AS t(id, city, district, display_code, stage_name, age, landmark, summary, service_description,
    availability, badge, publication, compliance, days_ago, price)
JOIN district d ON d.city_code = t.city AND d.code = t.district
ON CONFLICT DO NOTHING;

INSERT INTO listing_offer(id, listing_id, label, price_amount, service_count, duration_minutes, sort_order) VALUES
    ('30000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000001', '基础体验', 180, 1, 60, 1),
    ('30000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000001', '双次体验', 320, 2, 120, 2),
    ('30000000-0000-0000-0000-000000000003', '20000000-0000-0000-0000-000000000002', '讲解体验', 120, 1, 60, 1),
    ('30000000-0000-0000-0000-000000000004', '20000000-0000-0000-0000-000000000006', '漫游体验', 160, 1, 90, 1)
ON CONFLICT DO NOTHING;

INSERT INTO listing_contact(id, listing_id, channel, display_label, external_url, available, sort_order) VALUES
    ('40000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000001', 'TELEGRAM', '站点接洽入口', 'https://support.example.org/cd/inquiries', true, 1),
    ('40000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000001', 'WECHAT', '暂无', NULL, false, 2)
ON CONFLICT DO NOTHING;

INSERT INTO listing_media(id, listing_id, access_level, media_type, url, thumbnail_url, sort_order, private_thumbnail) VALUES
    ('50000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000001', 'PUBLIC', 'IMAGE', 'https://assets.example.org/covers/river.jpg', 'https://assets.example.org/thumbs/river.jpg', 1, false),
    ('50000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000001', 'PUBLIC', 'VIDEO', 'https://assets.example.org/covers/walk.mp4', 'https://assets.example.org/thumbs/walk.jpg', 2, false),
    ('50000000-0000-0000-0000-000000000004', '20000000-0000-0000-0000-000000000002', 'PUBLIC', 'IMAGE', 'https://assets.example.org/covers/park.jpg', 'https://assets.example.org/thumbs/park.jpg', 1, false)
ON CONFLICT DO NOTHING;

-- 演示实拍由应用内文件提供。重复执行种子时，只校正这份固定实拍的存储信息。
INSERT INTO listing_media(id, listing_id, access_level, media_type, url, thumbnail_url, sort_order, private_thumbnail)
VALUES
    ('50000000-0000-0000-0000-000000000003', '20000000-0000-0000-0000-000000000001', 'MEMBER_ONLY', 'IMAGE', NULL, NULL, 1, true)
ON CONFLICT (id) DO UPDATE SET url = NULL, thumbnail_url = NULL, private_thumbnail = true
WHERE listing_media.listing_id = EXCLUDED.listing_id AND listing_media.access_level = 'MEMBER_ONLY'
  AND (listing_media.url IS NOT NULL OR listing_media.thumbnail_url IS NOT NULL OR NOT listing_media.private_thumbnail);

INSERT INTO listing_tag(listing_id, tag_id)
SELECT l.id, t.id
FROM (VALUES ('cd', 'CD-101', 'adult-25-34'), ('cd', 'CD-101', 'real-shot'), ('cd', 'CD-101', 'studio'),
    ('cd', 'CD-101', 'newcomer'), ('cd', 'CD-102', 'adult-35-plus'), ('cd', 'CD-102', 'low-price'),
    ('cd', 'CD-102', 'guide'), ('cd', 'CD-103', 'adult-25-34'), ('cq', 'CQ-201', 'guide')
) AS membership(city, display_code, tag)
JOIN listing l ON l.city_code = membership.city AND l.display_code = membership.display_code
JOIN tag t ON t.code = membership.tag
ON CONFLICT DO NOTHING;

INSERT INTO collection(city_code, slug, title, description, cover_url, rule_mode, sort_order, publish_status) VALUES
    ('cd', 'studio', '工作室精选', '有工作室标签或由编辑选入的体验', 'https://assets.example.org/covers/studio.jpg', 'HYBRID', 1, 'PUBLISHED'),
    ('cd', 'intro', '入门体验', '提供入门体验的档案', 'https://assets.example.org/covers/intro.jpg', 'TAG_RULE', 2, 'PUBLISHED'),
    ('cd', 'editors', '编辑推荐', '按编辑选入顺序展示', NULL, 'MANUAL', 3, 'PUBLISHED'),
    ('cd', 'city-walk', '城市漫步', '城市文化讲解', NULL, 'TAG_RULE', 4, 'PUBLISHED'),
    ('cd', 'new', '新面孔', '近期加入站点的档案', NULL, 'TAG_RULE', 5, 'PUBLISHED'),
    ('cd', 'photos', '实拍专区', '提供实拍素材的档案', NULL, 'TAG_RULE', 6, 'PUBLISHED'),
    ('cd', 'weekend', '周末精选', '适合周末参加的体验', NULL, 'MANUAL', 7, 'PUBLISHED')
ON CONFLICT DO NOTHING;

INSERT INTO collection_tag(collection_id, tag_id)
SELECT c.id, t.id
FROM (VALUES ('studio', 'studio'), ('intro', 'low-price'), ('city-walk', 'guide'),
    ('new', 'newcomer'), ('photos', 'real-shot')) AS rules(slug, tag)
JOIN collection c ON c.city_code = 'cd' AND c.slug = rules.slug
JOIN tag t ON t.code = rules.tag
ON CONFLICT DO NOTHING;

INSERT INTO collection_listing(city_code, collection_id, listing_id, sort_order)
SELECT c.city_code, c.id, l.id, m.ordering
FROM (VALUES ('studio', 'CD-101', 1), ('studio', 'CD-102', 2), ('editors', 'CD-103', 1),
    ('weekend', 'CD-101', 1)) AS m(slug, display_code, ordering)
JOIN collection c ON c.city_code = 'cd' AND c.slug = m.slug
JOIN listing l ON l.city_code = c.city_code AND l.display_code = m.display_code
ON CONFLICT DO NOTHING;

INSERT INTO listing_code_alias(city_code, alias_code, listing_id) VALUES
    ('cd', '101', '20000000-0000-0000-0000-000000000001')
ON CONFLICT DO NOTHING;

-- 编辑部联调资料：相对时间窗使首次启用 seed 时能够对照新公告、历史公告及过期通知。
INSERT INTO site_notice(id, city_code, title, summary, content, starts_at, ends_at, enabled, sort_order)
VALUES ('40000000-0000-0000-0000-000000000001', NULL, '浏览指南', '站点入口与使用帮助', '请通过下方入口访问站点帮助。', CURRENT_TIMESTAMP - INTERVAL '1 day', NULL, true, 0),
       ('40000000-0000-0000-0000-000000000002', 'cd', '成都站目录更新', '本周目录已上线', '目录内容按城市展示。', CURRENT_TIMESTAMP - INTERVAL '1 hour', NULL, true, 1),
       ('40000000-0000-0000-0000-000000000003', 'cd', '上期维护通知', '维护已结束', '归档通知。', CURRENT_TIMESTAMP - INTERVAL '2 days', CURRENT_TIMESTAMP - INTERVAL '1 day', true, 2)
ON CONFLICT DO NOTHING;
INSERT INTO site_notice_link(notice_id, sort_order, label, url)
VALUES ('40000000-0000-0000-0000-000000000001', 0, '站点帮助', 'https://example.org/help'),
       ('40000000-0000-0000-0000-000000000002', 0, '目录说明', 'https://example.org/guide/cd')
ON CONFLICT DO NOTHING;

INSERT INTO announcement(id, city_code, category, title, summary, body, cover_url, thumbnail_url, source_name,
        source_avatar_url, topics, referenced_listing_codes, pinned, pin_order, publish_status, published_at)
VALUES ('41000000-0000-0000-0000-000000000001', NULL, 'OFFICIAL', '信息浏览须知', '编辑部公告', '使用地区切换可以查看分城信息，参阅[浏览指南](https://example.org/guide)。', 'https://example.org/media/guide.jpg', 'https://example.org/media/guide-thumb.jpg', '站点编辑部', 'https://example.org/media/editor.png', ARRAY['使用指南'], '{}', true, 0, 'PUBLISHED', CURRENT_TIMESTAMP - INTERVAL '5 days'),
       ('41000000-0000-0000-0000-000000000002', 'cd', 'NEWCOMER', '本周新档案', '成都站新增公开资料', '本周公开目录新增两份经审核的演示档案。', NULL, 'https://example.org/media/new-thumb.jpg', '成都编辑部', NULL, ARRAY['成都','更新'], ARRAY['CD-101','CD-102'], false, 0, 'PUBLISHED', CURRENT_TIMESTAMP - INTERVAL '2 hours'),
       ('41000000-0000-0000-0000-000000000003', 'cd', 'WEEKLY_REPORT', '成都站每周简报', '回顾本周更新', '本周完成目录和常见问题整理。', NULL, NULL, '成都编辑部', NULL, ARRAY['周报'], '{}', false, 0, 'PUBLISHED', CURRENT_TIMESTAMP - INTERVAL '4 days')
ON CONFLICT DO NOTHING;
INSERT INTO announcement_link(announcement_id, sort_order, label, url)
VALUES ('41000000-0000-0000-0000-000000000001', 0, '编辑部说明', 'https://example.org/guide')
ON CONFLICT DO NOTHING;

INSERT INTO faq_item(id, city_code, question, answer, sort_order, publish_status, updated_at)
VALUES ('42000000-0000-0000-0000-000000000001', NULL, '如何切换城市？', '从地区面板选择已开放的站点。', 0, 'PUBLISHED', CURRENT_TIMESTAMP),
       ('42000000-0000-0000-0000-000000000002', 'cd', '在哪里了解积分规则？', '积分说明以[本站规则](https://example.org/points)为准。', 1, 'PUBLISHED', CURRENT_TIMESTAMP),
       ('42000000-0000-0000-0000-000000000003', 'cd', '站点客服入口在哪里？', '在地区切换面板中选择当前站点的客服入口。', 2, 'PUBLISHED', CURRENT_TIMESTAMP)
ON CONFLICT DO NOTHING;

INSERT INTO entertainment_post(id, city_code, category, title, summary, body, cover_url, featured, publish_status, published_at)
VALUES ('43000000-0000-0000-0000-000000000001', 'cd', 'PRIVATE_CINEMA', '影院观影指南', '本周编辑精选', '可提前了解影厅开放时间和入场安排。', 'https://example.org/media/cinema.jpg', true, 'PUBLISHED', CURRENT_TIMESTAMP - INTERVAL '2 days'),
       ('43000000-0000-0000-0000-000000000002', 'cd', 'PRIVATE_CINEMA', '影厅主题导览', '周末观影参考', '场馆介绍与节目安排在资料入口中更新。', NULL, false, 'PUBLISHED', CURRENT_TIMESTAMP - INTERVAL '1 day'),
       ('43000000-0000-0000-0000-000000000003', 'cd', 'VPN', '网络隐私基础', '日常网络知识', '了解公共网络中常见的隐私设置。', NULL, false, 'PUBLISHED', CURRENT_TIMESTAMP - INTERVAL '3 days')
ON CONFLICT DO NOTHING;
INSERT INTO entertainment_media(post_id, sort_order, media_type, url, thumbnail_url)
VALUES ('43000000-0000-0000-0000-000000000001', 0, 'IMAGE', 'https://example.org/media/foyer.jpg', NULL),
       ('43000000-0000-0000-0000-000000000001', 1, 'VIDEO', 'https://example.org/media/tour.mp4', 'https://example.org/media/tour-thumb.jpg')
ON CONFLICT DO NOTHING;
INSERT INTO entertainment_link(post_id, sort_order, label, url)
VALUES ('43000000-0000-0000-0000-000000000001', 0, '场馆介绍', 'https://example.org/venues/cinema')
ON CONFLICT DO NOTHING;

-- 两个普通会员的本地联调密码均为 LocalDemo2026!，对应 DelegatingPasswordEncoder 的 BCrypt 格式。
INSERT INTO user_account(id, username, display_name, invite_code, status) VALUES
    ('50000000-0000-0000-0000-000000000001', 'demo_river', '河畔读者', 'RIVER2026', 'ACTIVE'),
    ('50000000-0000-0000-0000-000000000002', 'demo_pine', '松间访客', 'PINE2026', 'ACTIVE')
ON CONFLICT DO NOTHING;

INSERT INTO user_role(user_id, role)
SELECT id, 'MEMBER' FROM user_account WHERE id IN
    ('50000000-0000-0000-0000-000000000001', '50000000-0000-0000-0000-000000000002')
ON CONFLICT DO NOTHING;

INSERT INTO user_credential(user_id, password_hash, password_updated_at)
SELECT id, '{bcrypt}$2a$10$t1Hb79L5PLo9wgYdUrpxheCivZlEVCHPvVplLLhTx0oq0UlqOrrwO', now()
FROM user_account WHERE id IN
    ('50000000-0000-0000-0000-000000000001', '50000000-0000-0000-0000-000000000002')
ON CONFLICT DO NOTHING;

INSERT INTO external_identity(id, user_id, provider, external_user_id, external_username, external_display_name,
                              external_avatar_url, verified_at) VALUES
    ('51000000-0000-0000-0000-000000000001', '50000000-0000-0000-0000-000000000002', 'TELEGRAM',
     '900000000000000001', 'demo_pine_fixture', '松间访客', 'https://assets.example.org/avatar/pine.png',
     now() - interval '6 days')
ON CONFLICT DO NOTHING;

INSERT INTO user_referral(id, inviter_user_id, invitee_user_id, invite_code_used, status, qualified_at, created_at)
VALUES ('52000000-0000-0000-0000-000000000001', '50000000-0000-0000-0000-000000000001',
        '50000000-0000-0000-0000-000000000002', 'RIVER2026', 'QUALIFIED', now() - interval '6 days',
        now() - interval '7 days')
ON CONFLICT DO NOTHING;

INSERT INTO user_favorite(user_id, listing_id, city_code, created_at)
SELECT a.id, l.id, l.city_code, now() - f.days_ago * interval '1 day'
FROM (VALUES ('demo_river', 'CD-101', 2), ('demo_river', 'CD-102', 1), ('demo_pine', 'CD-103', 1))
     AS f(username, display_code, days_ago)
JOIN user_account a ON a.username = f.username
JOIN listing l ON l.city_code = 'cd' AND l.display_code = f.display_code
ON CONFLICT DO NOTHING;

-- 公开列表可比较置顶、匿名和凭证标记。未过审的两篇由 demo_river 在个人中心查看。
INSERT INTO report(id, city_code, listing_id, author_user_id, anonymous, experience_text,
                   value_rating, recommendation_rating, age_bracket, service_items, evidence_count,
                   has_verified_evidence, pinned, review_status, compliance_status, rejection_reason,
                   published_at, created_at)
SELECT sample.id::uuid, 'cd', '20000000-0000-0000-0000-000000000001', a.id, sample.anonymous,
       sample.experience, sample.rating, sample.rating, '25-34', ARRAY['到店体验'], sample.evidence_count,
       sample.evidence_count > 0, sample.pinned, sample.status, sample.compliance, sample.reason,
       CASE WHEN sample.status = 'APPROVED' THEN now() - sample.hours_ago * interval '1 hour' END,
       now() - (sample.hours_ago + 1) * interval '1 hour'
FROM (VALUES
    ('70000000-0000-0000-0000-000000000001', 'demo_river', false, '河畔摄影活动的集合地点容易找到，讲解员提前介绍了当天的步行路线。', 5, 0, true, 'APPROVED', 'VERIFIED', NULL, 12),
    ('70000000-0000-0000-0000-000000000002', 'demo_pine', false, '室内工作室的灯光演示很清楚，预约的体验时间与现场安排一致。', 4, 1, false, 'APPROVED', 'VERIFIED', NULL, 9),
    ('70000000-0000-0000-0000-000000000003', 'demo_pine', true, '这次匿名分享街景漫步的体验，沿途有足够的休息时间。', 4, 0, false, 'APPROVED', 'VERIFIED', NULL, 5),
    ('70000000-0000-0000-0000-000000000004', 'demo_river', false, '活动结束后整理了一份路线记录，已提交等待编辑核对。', 4, 0, false, 'PENDING_REVIEW', 'PENDING', NULL, 1),
    ('70000000-0000-0000-0000-000000000005', 'demo_river', false, '参观安排的部分细节还有待补充，希望下次记录得更完整。', 3, 0, false, 'REJECTED', 'PENDING', '场次信息不足，请补充后重新提交。', 3)
) AS sample(id, author, anonymous, experience, rating, evidence_count, pinned, status, compliance, reason, hours_ago)
JOIN user_account a ON a.username = sample.author
ON CONFLICT DO NOTHING;

-- 模拟保留期已结束的历史凭证，只保留核验所需的关系与决策，联调库不分发私有图片。
INSERT INTO media_asset(id, access_level, storage_scope, object_key, content_type, size_bytes, sha256,
                        width, height, processing_status, city_code, uploader_user_id, bound_owner_type,
                        bound_owner_id, retention_expires_at, created_at)
VALUES ('60000000-0000-0000-0000-000000000001', 'PRIVATE_REVIEW_EVIDENCE', 'private-review-evidence',
        '2026/01/60000000-0000-0000-0000-000000000001.png', 'image/png', 67,
        '2b68da0bae2b0490fd35a86cc49001cb7ee52777f41c5e772ca28aa76220cbf5', 1, 1, 'READY', 'cd',
        '50000000-0000-0000-0000-000000000002', 'REPORT', '70000000-0000-0000-0000-000000000002',
        now() - interval '1 hour', now() - interval '10 hours')
ON CONFLICT DO NOTHING;

INSERT INTO report_evidence(report_id, media_asset_id, sort_order, created_at) VALUES
    ('70000000-0000-0000-0000-000000000002', '60000000-0000-0000-0000-000000000001', 0, now() - interval '10 hours')
ON CONFLICT DO NOTHING;

-- 使用虚构的历史审核主体标识，两个联调账号都只授予 MEMBER。
INSERT INTO report_review_event(id, report_id, reviewer_user_id, decision, compliance_verified,
                                evidence_verified, reason, occurred_at)
SELECT sample.id::uuid, r.id, '71000000-0000-0000-0000-000000000001',
       CASE WHEN r.review_status = 'APPROVED' THEN 'APPROVE' ELSE 'REJECT' END,
       r.compliance_status = 'VERIFIED', r.has_verified_evidence, r.rejection_reason,
       coalesce(r.published_at, r.created_at + interval '1 hour')
FROM (VALUES
    ('72000000-0000-0000-0000-000000000001', '70000000-0000-0000-0000-000000000001'),
    ('72000000-0000-0000-0000-000000000002', '70000000-0000-0000-0000-000000000002'),
    ('72000000-0000-0000-0000-000000000003', '70000000-0000-0000-0000-000000000003'),
    ('72000000-0000-0000-0000-000000000005', '70000000-0000-0000-0000-000000000005')
) AS sample(id, report_id)
JOIN report r ON r.id = sample.report_id::uuid
ON CONFLICT DO NOTHING;

-- 两位演示会员均可在大厅出价；历史场次的截止日作为整组样例的固定时间锚点，重复执行保留原快照。
INSERT INTO external_identity(id, user_id, provider, external_user_id, external_display_name, verified_at)
VALUES ('51000000-0000-0000-0000-000000000002', '50000000-0000-0000-0000-000000000001',
        'TELEGRAM', '900000000000000002', '河畔读者', now() - interval '10 days')
ON CONFLICT DO NOTHING;

INSERT INTO auction_session(id, title, item_description, rules_text, notice_text, starts_at, scheduled_ends_at,
                            effective_ends_at, status, highest_bid_amount, highest_bidder_user_id, bid_count, settled_at)
VALUES ('91000000-0000-0000-0000-000000000001', '往期工兵资格竞拍', '一期工兵资格', '最高有效出价中标。',
        '结算后授予中标会员资格。', now() - interval '9 days', now() - interval '8 days', now() - interval '8 days',
        'SETTLED', 300, '50000000-0000-0000-0000-000000000002', 2, now() - interval '8 days'),
       ('91000000-0000-0000-0000-000000000002', '本期工兵资格竞拍', '一期工兵资格', '起拍 200 分，每次至少加价 100 分。',
        '出价时冻结差额，未中标积分在结算后返还。', now() - interval '1 hour', now() + interval '7 days',
        now() + interval '7 days', 'ACTIVE', NULL, NULL, 0, NULL)
ON CONFLICT DO NOTHING;

INSERT INTO auction_bid(id, auction_id, bidder_user_id, bid_amount, incremental_freeze_amount,
                        triggered_extension_seconds, placed_at)
SELECT b.bid_id::uuid, s.id, a.id, b.amount, b.amount, 0, s.settled_at - b.minutes * interval '1 minute'
FROM (VALUES ('92000000-0000-0000-0000-000000000001', 'demo_river', 200, 20),
             ('92000000-0000-0000-0000-000000000002', 'demo_pine', 300, 10)) AS b(bid_id, username, amount, minutes)
JOIN user_account a ON a.username=b.username
CROSS JOIN auction_session s WHERE s.id='91000000-0000-0000-0000-000000000001'
ON CONFLICT DO NOTHING;

INSERT INTO auction_participant_hold(auction_id, user_id, highest_bid_amount, frozen_points, settlement_state, settled_at)
SELECT s.id, b.bidder_user_id, b.bid_amount, 0,
       CASE WHEN s.highest_bidder_user_id=b.bidder_user_id THEN 'SETTLED_WINNER' ELSE 'REFUNDED' END, s.settled_at
FROM auction_session s JOIN auction_bid b ON s.id=b.auction_id
WHERE s.id='91000000-0000-0000-0000-000000000001'
ON CONFLICT DO NOTHING;

INSERT INTO auction_qualification(id, auction_id, user_id, qualification_code, qualification_name, granted_at)
SELECT '93000000-0000-0000-0000-000000000001', id, highest_bidder_user_id,
       reward_qualification_code, reward_qualification_name, settled_at
FROM auction_session WHERE id='91000000-0000-0000-0000-000000000001'
ON CONFLICT DO NOTHING;

INSERT INTO speech_daily_stat(stat_date, user_id, message_count, synced_at)
SELECT (s.settled_at AT TIME ZONE 'UTC')::date + days.n, a.id,
       CASE WHEN a.username='demo_pine' THEN 35 ELSE 20 END + days.n, s.settled_at + days.n * interval '1 day'
FROM auction_session s CROSS JOIN generate_series(2, 8) AS days(n)
CROSS JOIN user_account a WHERE s.id='91000000-0000-0000-0000-000000000001' AND a.username IN ('demo_pine','demo_river')
ON CONFLICT DO NOTHING;

INSERT INTO speech_daily_ranking(stat_date, user_id, rank_position, message_count, reward_points, settlement_status, settled_at)
SELECT t.stat_date, t.user_id, CASE WHEN a.username='demo_pine' THEN 1 ELSE 2 END, t.message_count,
       CASE WHEN t.stat_date=days.today THEN 0 WHEN a.username='demo_pine' THEN 100 ELSE 50 END,
       CASE WHEN t.stat_date=days.today THEN 'UNSETTLED' ELSE 'SETTLED' END,
       CASE WHEN t.stat_date<days.today THEN (t.stat_date + 1)::timestamp AT TIME ZONE 'UTC' END
FROM speech_daily_stat t JOIN user_account a ON a.id=t.user_id
CROSS JOIN (SELECT (settled_at AT TIME ZONE 'UTC')::date + 8 AS today FROM auction_session
            WHERE id='91000000-0000-0000-0000-000000000001') days
WHERE a.username IN ('demo_pine','demo_river') AND t.stat_date BETWEEN days.today-6 AND days.today
ON CONFLICT DO NOTHING;

INSERT INTO speech_settlement_day(stat_date, settled_at)
SELECT DISTINCT r.stat_date, r.settled_at FROM speech_daily_ranking r
JOIN auction_session s ON s.id='91000000-0000-0000-0000-000000000001'
WHERE r.stat_date BETWEEN (s.settled_at AT TIME ZONE 'UTC')::date+2 AND (s.settled_at AT TIME ZONE 'UTC')::date+7
AND r.settlement_status='SETTLED'
ON CONFLICT DO NOTHING;

-- 每人完成一次历史任务，再经历各自的竞拍与六日奖励。逐笔余额由窗口和计算，与账户终值可对账。
INSERT INTO incentive_task(id, code, title, description, target_value, reward_points, reward_reputation, enabled)
VALUES ('81000000-0000-0000-0000-000000000001', 'DEMO_WELCOME', '会员参与体验', '本地演示任务', 1, 2000, 5, true)
ON CONFLICT DO NOTHING;

INSERT INTO user_task_progress(user_id, task_id, current_value, status, claimed_at)
SELECT a.id, '81000000-0000-0000-0000-000000000001', 1, 'CLAIMED', s.starts_at - interval '1 day'
FROM user_account a CROSS JOIN auction_session s
WHERE a.username IN ('demo_river','demo_pine') AND s.id='91000000-0000-0000-0000-000000000001'
ON CONFLICT DO NOTHING;

INSERT INTO incentive_account(user_id, available_points, frozen_points, reputation_score)
SELECT id, 2300, 0, 5 FROM user_account WHERE username IN ('demo_river','demo_pine')
ON CONFLICT DO NOTHING;

INSERT INTO reputation_event(id, user_id, event_type, delta, balance_after, idempotency_key, reference_type,
                             reference_id, description, occurred_at)
SELECT gen_random_uuid(), user_id, 'TASK_REWARD', 5, 5, 'reputation:task:' || task_id || ':' || user_id,
       'TASK', task_id, '会员体验任务信誉奖励', claimed_at
FROM user_task_progress WHERE task_id='81000000-0000-0000-0000-000000000001'
ON CONFLICT DO NOTHING;

WITH entries(user_id, entry_type, available_delta, frozen_delta, key, ref_type, ref_id, description, occurred_at) AS (
    SELECT p.user_id, 'TASK_REWARD', 2000, 0, 'task:' || p.task_id || ':' || p.user_id, 'TASK', p.task_id,
           '会员体验任务积分', p.claimed_at
    FROM user_task_progress p WHERE p.task_id='81000000-0000-0000-0000-000000000001'
    UNION ALL
    SELECT b.bidder_user_id, 'AUCTION_FREEZE', -b.bid_amount, b.bid_amount, 'auction-freeze:' || b.id,
           'AUCTION', b.auction_id, '出价冻结', b.placed_at
    FROM auction_bid b WHERE b.auction_id='91000000-0000-0000-0000-000000000001'
    UNION ALL
    SELECT h.user_id, CASE WHEN h.settlement_state='REFUNDED' THEN 'AUCTION_REFUND' ELSE 'AUCTION_SETTLE_DEDUCT' END,
           CASE WHEN h.settlement_state='REFUNDED' THEN h.highest_bid_amount ELSE 0 END, -h.highest_bid_amount,
           CASE WHEN h.settlement_state='REFUNDED' THEN 'auction-refund:' ELSE 'auction-win:' END || h.auction_id || ':' || h.user_id,
           'AUCTION', h.auction_id, '往期场次结算', h.settled_at
    FROM auction_participant_hold h WHERE h.auction_id='91000000-0000-0000-0000-000000000001'
    UNION ALL
    SELECT r.user_id, 'SPEECH_RANKING_REWARD', r.reward_points, 0, 'speech-rank:' || r.stat_date || ':' || r.user_id,
           'SPEECH_RANKING', r.user_id, '每日发言排行奖励', r.settled_at
    FROM speech_daily_ranking r JOIN auction_session s ON s.id='91000000-0000-0000-0000-000000000001'
    JOIN user_account a ON a.id=r.user_id AND a.username IN ('demo_river','demo_pine')
    WHERE r.stat_date BETWEEN (s.settled_at AT TIME ZONE 'UTC')::date+2 AND (s.settled_at AT TIME ZONE 'UTC')::date+7
      AND r.settlement_status='SETTLED'
)
INSERT INTO points_ledger(id, user_id, entry_type, available_delta, frozen_delta, available_balance_after,
                          frozen_balance_after, idempotency_key, reference_type, reference_id, description, occurred_at)
SELECT gen_random_uuid(), user_id, entry_type, available_delta, frozen_delta, sum(available_delta) OVER history,
       sum(frozen_delta) OVER history, key, ref_type, ref_id, description, occurred_at
FROM entries WINDOW history AS (PARTITION BY user_id ORDER BY occurred_at, key ROWS UNBOUNDED PRECEDING)
ON CONFLICT DO NOTHING;
