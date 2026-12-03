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

INSERT INTO listing_media(id, listing_id, access_level, media_type, url, thumbnail_url, sort_order) VALUES
    ('50000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000001', 'PUBLIC', 'IMAGE', 'https://assets.example.org/covers/river.jpg', 'https://assets.example.org/thumbs/river.jpg', 1),
    ('50000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000001', 'PUBLIC', 'VIDEO', 'https://assets.example.org/covers/walk.mp4', 'https://assets.example.org/thumbs/walk.jpg', 2),
    ('50000000-0000-0000-0000-000000000003', '20000000-0000-0000-0000-000000000001', 'MEMBER_ONLY', 'IMAGE', 'https://members.example.org/photos/studio.jpg', 'https://members.example.org/thumbs/studio.jpg', 1),
    ('50000000-0000-0000-0000-000000000004', '20000000-0000-0000-0000-000000000002', 'PUBLIC', 'IMAGE', 'https://assets.example.org/covers/park.jpg', 'https://assets.example.org/thumbs/park.jpg', 1)
ON CONFLICT DO NOTHING;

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
