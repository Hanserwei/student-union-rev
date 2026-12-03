-- 结构化导航使用数据库协议约束，完整 URL 由领域与公开投影验证。
CREATE DOMAIN content_https_url AS text
    CHECK (VALUE ~* '^https://[^/@?#[:space:]]+([/?#][^[:space:]]*)?$'
        AND position(chr(92) IN VALUE) = 0);

-- SQL 保证正文非空白。应用在编辑保存与公开投影时解析 CommonMark 语法树，识别导航与 HTML 节点。
CREATE DOMAIN content_body AS text
    CHECK (btrim(VALUE) <> '');

CREATE TABLE site_notice (
    id uuid PRIMARY KEY,
    city_code varchar(16) REFERENCES city(code),
    title text NOT NULL CHECK (btrim(title) <> ''),
    summary text NOT NULL CHECK (btrim(summary) <> ''),
    content content_body NOT NULL,
    starts_at timestamptz NOT NULL,
    ends_at timestamptz,
    enabled boolean NOT NULL,
    sort_order integer NOT NULL CHECK (sort_order >= 0),
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modified_by text NOT NULL DEFAULT 'system',
    CHECK (ends_at IS NULL OR ends_at > starts_at)
);
CREATE INDEX site_notice_active_idx ON site_notice(city_code, starts_at, ends_at, sort_order) WHERE enabled;

CREATE TABLE site_notice_link (
    notice_id uuid NOT NULL REFERENCES site_notice(id) ON DELETE CASCADE,
    sort_order integer NOT NULL CHECK (sort_order >= 0),
    label text NOT NULL CHECK (btrim(label) <> ''),
    url content_https_url NOT NULL,
    PRIMARY KEY (notice_id, sort_order)
);

CREATE TABLE announcement (
    id uuid PRIMARY KEY,
    city_code varchar(16) REFERENCES city(code),
    category text NOT NULL CHECK (category IN ('OFFICIAL', 'NEWCOMER', 'WEEKLY_REPORT')),
    title text NOT NULL CHECK (btrim(title) <> ''),
    summary text NOT NULL CHECK (btrim(summary) <> ''),
    body content_body NOT NULL,
    cover_url content_https_url,
    thumbnail_url content_https_url,
    source_name text NOT NULL CHECK (btrim(source_name) <> ''),
    source_avatar_url content_https_url,
    topics text[] NOT NULL DEFAULT '{}',
    referenced_listing_codes text[] NOT NULL DEFAULT '{}',
    pinned boolean NOT NULL,
    pin_order integer NOT NULL CHECK (pin_order >= 0),
    publish_status text NOT NULL CHECK (publish_status IN ('DRAFT', 'PUBLISHED', 'UNPUBLISHED')),
    published_at timestamptz,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modified_by text NOT NULL DEFAULT 'system',
    CHECK (publish_status <> 'PUBLISHED' OR published_at IS NOT NULL)
);
CREATE INDEX announcement_feed_idx ON announcement(city_code, pinned DESC, pin_order, published_at DESC, id DESC)
    WHERE publish_status = 'PUBLISHED';

CREATE TABLE announcement_link (
    announcement_id uuid NOT NULL REFERENCES announcement(id) ON DELETE CASCADE,
    sort_order integer NOT NULL CHECK (sort_order >= 0),
    label text NOT NULL CHECK (btrim(label) <> ''),
    url content_https_url NOT NULL,
    PRIMARY KEY (announcement_id, sort_order)
);

CREATE TABLE faq_item (
    id uuid PRIMARY KEY,
    city_code varchar(16) REFERENCES city(code),
    question text NOT NULL CHECK (btrim(question) <> ''),
    answer content_body NOT NULL,
    sort_order integer NOT NULL CHECK (sort_order >= 0),
    publish_status text NOT NULL CHECK (publish_status IN ('DRAFT', 'PUBLISHED', 'UNPUBLISHED')),
    updated_at timestamptz NOT NULL,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modified_by text NOT NULL DEFAULT 'system'
);
CREATE INDEX faq_public_idx ON faq_item(city_code, sort_order, id) WHERE publish_status = 'PUBLISHED';

CREATE TABLE entertainment_post (
    id uuid PRIMARY KEY,
    city_code varchar(16) NOT NULL REFERENCES city(code),
    category text NOT NULL CHECK (category IN ('ZHUALONGJIN', 'BANTAO', 'SILICONE_DOLL', 'PRIVATE_CINEMA', 'VPN', 'OUTCALL')),
    title text NOT NULL CHECK (btrim(title) <> ''),
    summary text NOT NULL CHECK (btrim(summary) <> ''),
    body content_body NOT NULL,
    cover_url content_https_url,
    featured boolean NOT NULL,
    publish_status text NOT NULL CHECK (publish_status IN ('DRAFT', 'PUBLISHED', 'UNPUBLISHED')),
    published_at timestamptz,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modified_by text NOT NULL DEFAULT 'system',
    CHECK (publish_status <> 'PUBLISHED' OR published_at IS NOT NULL)
);
CREATE INDEX entertainment_channel_idx ON entertainment_post(city_code, category, featured, published_at DESC, id DESC)
    WHERE publish_status = 'PUBLISHED';

CREATE TABLE entertainment_media (
    post_id uuid NOT NULL REFERENCES entertainment_post(id) ON DELETE CASCADE,
    sort_order integer NOT NULL CHECK (sort_order >= 0),
    media_type text NOT NULL CHECK (media_type IN ('IMAGE', 'VIDEO')),
    url content_https_url NOT NULL,
    thumbnail_url content_https_url,
    PRIMARY KEY (post_id, sort_order)
);

CREATE TABLE entertainment_link (
    post_id uuid NOT NULL REFERENCES entertainment_post(id) ON DELETE CASCADE,
    sort_order integer NOT NULL CHECK (sort_order >= 0),
    label text NOT NULL CHECK (btrim(label) <> ''),
    url content_https_url NOT NULL,
    PRIMARY KEY (post_id, sort_order)
);
