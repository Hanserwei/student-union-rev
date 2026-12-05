-- 公开媒体列沿用无凭据 HTTPS 外链约束，并接纳与 PublicMediaUrl 相同的本站对象路径。
-- 数据库直接匹配原始字符串，编码分隔符、查询或片段不能绕过本站路径白名单。
CREATE DOMAIN public_media_url AS text CHECK (
    (VALUE ~* '^https://[^/@?#[:space:]]+([/?#][^[:space:]]*)?$' AND position(chr(92) IN VALUE) = 0)
    OR VALUE COLLATE "C" ~ ('^/api/v1/public/media/(listing-public|content-cover|collection-cover|activity-cover|auction-cover)'
        || '/[0-9]{4}/(0[1-9]|1[0-2])/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}'
        || '[.](jpg|png|gif|webp|mp4|webm)$'));

-- 会员实拍仅凭私有存储标识定位；原件和缩略图的公开地址均须为空。
ALTER TABLE listing_media
    DROP CONSTRAINT listing_media_url_check,
    DROP CONSTRAINT listing_media_thumbnail_url_check,
    ALTER COLUMN url TYPE public_media_url,
    ALTER COLUMN thumbnail_url TYPE public_media_url,
    ADD CONSTRAINT listing_member_media_has_no_public_url CHECK (
        access_level <> 'MEMBER_ONLY' OR (url IS NULL AND thumbnail_url IS NULL));
ALTER TABLE collection
    DROP CONSTRAINT collection_cover_url_check,
    ALTER COLUMN cover_url TYPE public_media_url;

-- 来源头像与站外导航继续使用 content_https_url。
ALTER TABLE announcement
    ALTER COLUMN cover_url TYPE public_media_url,
    ALTER COLUMN thumbnail_url TYPE public_media_url;
ALTER TABLE entertainment_post ALTER COLUMN cover_url TYPE public_media_url;
ALTER TABLE entertainment_media
    ALTER COLUMN url TYPE public_media_url,
    ALTER COLUMN thumbnail_url TYPE public_media_url;
ALTER TABLE incentive_activity ALTER COLUMN cover_url TYPE public_media_url;
ALTER TABLE auction_session ALTER COLUMN cover_url TYPE public_media_url;
