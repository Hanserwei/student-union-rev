-- 固定时钟为 2026-03-04T00:00Z，恰好开始与恰好结束的通知分处窗口两侧。
INSERT INTO site_notice(id, city_code, title, summary, content, starts_at, ends_at, enabled, sort_order)
SELECT gen_random_uuid(), city_code, '通知', '摘要', '正文', starts_at::timestamptz, ends_at::timestamptz, enabled, 0
FROM (VALUES
    (null, '2026-03-04 00:00Z', null, true),
    ('cd', '2026-03-03 00:00Z', '2026-03-05 00:00Z', true),
    ('cq', '2026-03-03 00:00Z', null, true),
    ('cd', '2026-03-03 00:00Z', '2026-03-04 00:00Z', true),
    ('cd', '2026-03-04 00:01Z', null, true),
    ('cd', '2026-03-03 00:00Z', null, false)
) n(city_code, starts_at, ends_at, enabled);

INSERT INTO announcement(id, city_code, category, title, summary, body, source_name, pinned, pin_order, publish_status, published_at)
SELECT gen_random_uuid(), city_code, 'OFFICIAL', '公告', '摘要', '正文', '站点', false, 0, status, '2026-03-03 00:00Z'
FROM (VALUES ('cd','PUBLISHED'), ('cd','DRAFT'), ('cd','UNPUBLISHED'), ('cq','PUBLISHED'), (null,'PUBLISHED')) a(city_code, status);

INSERT INTO faq_item(id, city_code, question, answer, sort_order, publish_status, updated_at)
SELECT gen_random_uuid(), city_code, '问题', '答复', 0, status, '2026-03-03 00:00Z'
FROM (VALUES ('cd','PUBLISHED'), (null,'PUBLISHED'), ('cq','PUBLISHED'), ('cd','UNPUBLISHED')) q(city_code, status);

INSERT INTO entertainment_post(id, city_code, category, title, summary, body, featured, publish_status, published_at)
SELECT gen_random_uuid(), city_code, 'PRIVATE_CINEMA', '活动', '简介', '正文', false, status, '2026-03-03 00:00Z'
FROM (VALUES ('cd','PUBLISHED'), ('cq','PUBLISHED'), ('cd','DRAFT')) e(city_code, status);
