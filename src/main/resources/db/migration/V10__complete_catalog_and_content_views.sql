-- 只有获准公开展示的属性进入档案；公开认证日期与内部核验日志分别维护。
ALTER TABLE listing
    ADD COLUMN height_cm integer CHECK (height_cm > 0),
    ADD COLUMN weight_description text CHECK (length(weight_description) BETWEEN 1 AND 80),
    ADD COLUMN cup_description text CHECK (length(cup_description) BETWEEN 1 AND 40),
    ADD COLUMN public_verified_on date,
    DROP CONSTRAINT listing_availability_status_check,
    ADD CHECK (availability_status IN ('OPEN','RESTING','UNKNOWN'));
ALTER TABLE listing_contact DROP CONSTRAINT listing_contact_channel_check,
    ADD CHECK (channel IN ('TELEGRAM','WECHAT','QQ','YUNI','PHONE'));

ALTER TABLE faq_item
    ADD COLUMN category text NOT NULL DEFAULT '',
    ADD COLUMN keywords text[] NOT NULL DEFAULT '{}';

-- 旧版允许跨城错配。保留收藏关系，以其引用的实际档案所在城市修正派生列。
UPDATE user_favorite f SET city_code=l.city_code FROM listing l
WHERE f.listing_id=l.id AND f.city_code<>l.city_code;
-- 完全丢失档案的孤立记录须由维护者检查处理，迁移不会静默丢弃历史数据。
ALTER TABLE user_favorite ADD CONSTRAINT user_favorite_listing_city_fk
    FOREIGN KEY (city_code,listing_id) REFERENCES listing(city_code,id) ON DELETE CASCADE;

-- catalog 只读 SQL 契约，只导出可展示标识供收藏页在同一数据库快照内计数与分页。
CREATE VIEW catalog_visible_listing_identity AS
    SELECT l.id, l.city_code FROM listing l JOIN city c ON c.code=l.city_code
    WHERE c.enabled AND l.publish_status='PUBLISHED' AND l.compliance_status='VERIFIED';

-- 公共轮播依靠 HTTPS 来源；会员文件按 UUID 存入私有目录，新文件不需要伪造外链。
-- 保留旧来源给运营迁移素材，API 不会将这些地址传给客户端。
ALTER TABLE listing_media ALTER COLUMN url DROP NOT NULL,
    ADD COLUMN private_thumbnail boolean NOT NULL DEFAULT false,
    ADD CHECK (access_level <> 'PUBLIC' OR (url IS NOT NULL AND NOT private_thumbnail));
