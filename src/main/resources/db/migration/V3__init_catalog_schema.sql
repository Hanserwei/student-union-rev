-- 固定 Unicode 空白与控制字符分类；历史编号中的加号、@ 和组合字符保持原样。
CREATE FUNCTION catalog_valid_path_segment(value text) RETURNS boolean
    LANGUAGE sql IMMUTABLE STRICT PARALLEL SAFE
    RETURN value NOT IN ('', '.', '..')
    AND value COLLATE "pg_c_utf8" !~ '[[:cntrl:][:space:]/;?#%]'
    AND strpos(value, chr(92)) = 0;

CREATE TABLE listing (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    city_code varchar(16) NOT NULL REFERENCES city(code),
    display_code text NOT NULL CHECK (catalog_valid_path_segment(display_code)
        AND display_code NOT IN ('filters', 'suggest', 'search')),
    district_id uuid NOT NULL,
    stage_name text NOT NULL CHECK (btrim(stage_name) <> ''),
    landmark text NOT NULL DEFAULT '',
    profile_summary text NOT NULL DEFAULT '',
    age integer CHECK (age >= 18),
    service_description text NOT NULL DEFAULT '',
    verified_badge boolean NOT NULL DEFAULT false,
    availability_status text NOT NULL DEFAULT 'RESTING' CHECK (availability_status IN ('OPEN', 'RESTING')),
    publish_status text NOT NULL DEFAULT 'DRAFT' CHECK (publish_status IN ('DRAFT', 'PUBLISHED', 'UNPUBLISHED')),
    compliance_status text NOT NULL DEFAULT 'PENDING' CHECK (compliance_status IN ('PENDING', 'VERIFIED', 'REVOKED')),
    compliance_verified_at timestamptz,
    compliance_verified_by text,
    min_price_amount integer CHECK (min_price_amount > 0),
    published_at timestamptz,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(), created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT now(), modified_by text NOT NULL DEFAULT 'system',
    UNIQUE (city_code, display_code),
    UNIQUE (city_code, id),
    FOREIGN KEY (city_code, district_id) REFERENCES district(city_code, id),
    CHECK (compliance_status <> 'VERIFIED' OR (age IS NOT NULL AND compliance_verified_at IS NOT NULL
        AND compliance_verified_by IS NOT NULL AND btrim(compliance_verified_by) <> '')),
    CHECK (publish_status <> 'PUBLISHED' OR (compliance_status = 'VERIFIED' AND published_at IS NOT NULL
        AND published_at >= compliance_verified_at))
);

CREATE INDEX listing_city_district_time_idx
    ON listing(city_code, publish_status, compliance_status, district_id, published_at DESC, id DESC);
CREATE INDEX listing_city_time_idx
    ON listing(city_code, publish_status, compliance_status, published_at DESC, id DESC);
CREATE INDEX listing_city_price_idx
    ON listing(city_code, publish_status, compliance_status, min_price_amount, id DESC);

CREATE TABLE listing_offer (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id uuid NOT NULL REFERENCES listing(id) ON DELETE CASCADE,
    label text NOT NULL CHECK (btrim(label) <> ''),
    price_amount integer NOT NULL CHECK (price_amount > 0),
    currency varchar(3) NOT NULL DEFAULT 'CNY' CHECK (currency ~ '^[A-Z]{3}$'),
    service_count integer NOT NULL DEFAULT 1 CHECK (service_count > 0),
    duration_minutes integer CHECK (duration_minutes > 0),
    sort_order integer NOT NULL DEFAULT 0 CHECK (sort_order >= 0)
);
CREATE INDEX listing_offer_order_idx ON listing_offer(listing_id, sort_order, id);

CREATE TABLE listing_contact (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id uuid NOT NULL REFERENCES listing(id) ON DELETE CASCADE,
    channel text NOT NULL CHECK (channel IN ('TELEGRAM', 'WECHAT', 'QQ')),
    display_label text NOT NULL CHECK (btrim(display_label) <> ''),
    external_url text CHECK (external_url ~* '^https://[^/[:space:]?#@]+([/?#][^[:space:]]*)?$'),
    available boolean NOT NULL DEFAULT false,
    sort_order integer NOT NULL DEFAULT 0 CHECK (sort_order >= 0),
    CHECK (available = (external_url IS NOT NULL))
);
CREATE INDEX listing_contact_order_idx ON listing_contact(listing_id, sort_order, id);

CREATE TABLE listing_media (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id uuid NOT NULL REFERENCES listing(id) ON DELETE CASCADE,
    access_level text NOT NULL CHECK (access_level IN ('PUBLIC', 'MEMBER_ONLY')),
    media_type text NOT NULL CHECK (media_type IN ('IMAGE', 'VIDEO')),
    url text NOT NULL CHECK (url ~* '^https://[^/[:space:]?#@]+([/?#][^[:space:]]*)?$'),
    thumbnail_url text CHECK (thumbnail_url ~* '^https://[^/[:space:]?#@]+([/?#][^[:space:]]*)?$'),
    sort_order integer NOT NULL DEFAULT 0 CHECK (sort_order >= 0)
);
CREATE INDEX listing_media_access_order_idx ON listing_media(listing_id, access_level, sort_order, id);

CREATE TABLE tag_group (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code text NOT NULL UNIQUE CHECK (btrim(code) <> ''),
    name text NOT NULL CHECK (btrim(name) <> ''),
    multi_select boolean NOT NULL DEFAULT true,
    sort_order integer NOT NULL DEFAULT 0 CHECK (sort_order >= 0),
    enabled boolean NOT NULL DEFAULT true,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(), created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT now(), modified_by text NOT NULL DEFAULT 'system'
);

CREATE TABLE tag (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    group_id uuid NOT NULL REFERENCES tag_group(id),
    code text NOT NULL UNIQUE CHECK (btrim(code) <> ''),
    name text NOT NULL CHECK (btrim(name) <> ''),
    description text NOT NULL DEFAULT '',
    support_note text,
    quick_filter boolean NOT NULL DEFAULT false,
    sort_order integer NOT NULL DEFAULT 0 CHECK (sort_order >= 0),
    enabled boolean NOT NULL DEFAULT true,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(), created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT now(), modified_by text NOT NULL DEFAULT 'system'
);
CREATE INDEX tag_group_order_idx ON tag(group_id, enabled, sort_order, id);

CREATE TABLE listing_tag (
    listing_id uuid NOT NULL REFERENCES listing(id) ON DELETE CASCADE,
    tag_id uuid NOT NULL REFERENCES tag(id),
    PRIMARY KEY (listing_id, tag_id)
);
CREATE INDEX listing_tag_reverse_idx ON listing_tag(tag_id, listing_id);

CREATE TABLE collection (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    city_code varchar(16) NOT NULL REFERENCES city(code),
    slug text NOT NULL CHECK (catalog_valid_path_segment(slug)),
    title text NOT NULL CHECK (btrim(title) <> ''),
    description text NOT NULL DEFAULT '',
    cover_url text CHECK (cover_url ~* '^https://[^/[:space:]?#@]+([/?#][^[:space:]]*)?$'),
    rule_mode text NOT NULL CHECK (rule_mode IN ('TAG_RULE', 'MANUAL', 'HYBRID')),
    sort_order integer NOT NULL DEFAULT 0 CHECK (sort_order >= 0),
    publish_status text NOT NULL DEFAULT 'DRAFT' CHECK (publish_status IN ('DRAFT', 'PUBLISHED', 'UNPUBLISHED')),
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(), created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT now(), modified_by text NOT NULL DEFAULT 'system',
    UNIQUE (city_code, slug),
    UNIQUE (city_code, id)
);
CREATE INDEX collection_city_order_idx ON collection(city_code, publish_status, sort_order, id);

CREATE TABLE collection_tag (
    collection_id uuid NOT NULL REFERENCES collection(id) ON DELETE CASCADE,
    tag_id uuid NOT NULL REFERENCES tag(id),
    PRIMARY KEY (collection_id, tag_id)
);
-- 同城复合外键也覆盖手工选入，防止将其他城市档案的成员关系写入本市专区。
CREATE TABLE collection_listing (
    city_code varchar(16) NOT NULL,
    collection_id uuid NOT NULL,
    listing_id uuid NOT NULL,
    sort_order integer NOT NULL DEFAULT 0 CHECK (sort_order >= 0),
    PRIMARY KEY (collection_id, listing_id),
    FOREIGN KEY (city_code, collection_id) REFERENCES collection(city_code, id) ON DELETE CASCADE,
    FOREIGN KEY (city_code, listing_id) REFERENCES listing(city_code, id) ON DELETE CASCADE
);
CREATE TABLE listing_code_alias (
    city_code varchar(16) NOT NULL,
    alias_code text NOT NULL CHECK (catalog_valid_path_segment(alias_code)),
    listing_id uuid NOT NULL,
    PRIMARY KEY (city_code, alias_code),
    FOREIGN KEY (city_code, listing_id) REFERENCES listing(city_code, id) ON DELETE CASCADE
);
CREATE INDEX listing_code_alias_listing_idx ON listing_code_alias(listing_id);
