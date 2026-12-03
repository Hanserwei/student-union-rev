CREATE TABLE city (
    code varchar(16) PRIMARY KEY CHECK (code ~ '^[a-z0-9]{1,16}$'),
    name text NOT NULL CHECK (btrim(name) <> ''),
    site_domain text NOT NULL UNIQUE,
    support_contact_url text CHECK (support_contact_url ~* '^https://[^/@?#[:space:]]+([/?#][^[:space:]]*)?$'
        AND position(chr(92) IN support_contact_url) = 0),
    enabled boolean NOT NULL DEFAULT true,
    sort_order integer NOT NULL DEFAULT 0 CHECK (sort_order >= 0),
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT now(),
    modified_by text NOT NULL DEFAULT 'system'
);

CREATE TABLE district (
    id uuid PRIMARY KEY,
    city_code varchar(16) NOT NULL REFERENCES city(code),
    code text NOT NULL CHECK (btrim(code) <> ''),
    name text NOT NULL CHECK (btrim(name) <> ''),
    enabled boolean NOT NULL DEFAULT true,
    sort_order integer NOT NULL DEFAULT 0 CHECK (sort_order >= 0),
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT now(),
    modified_by text NOT NULL DEFAULT 'system',
    UNIQUE (city_code, code),
    -- 允许业务表通过复合外键校验行政区与档案的城市一致。
    UNIQUE (city_code, id)
);
CREATE INDEX district_city_enabled_order_idx ON district (city_code, enabled, sort_order);
