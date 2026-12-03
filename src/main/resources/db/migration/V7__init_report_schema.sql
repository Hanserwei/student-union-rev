CREATE TABLE report (
    id uuid PRIMARY KEY,
    city_code varchar(16) NOT NULL,
    listing_id uuid NOT NULL,
    author_user_id uuid REFERENCES user_account(id),
    anonymous boolean NOT NULL DEFAULT false,
    experience_text text NOT NULL CHECK (char_length(btrim(experience_text)) BETWEEN 10 AND 5000),
    value_rating smallint NOT NULL CHECK (value_rating BETWEEN 1 AND 5),
    recommendation_rating smallint NOT NULL CHECK (recommendation_rating BETWEEN 1 AND 5),
    height_label text,
    age_bracket text NOT NULL CHECK (age_bracket IN ('18-24', '25-34', '35-44', '45+')),
    body_type_label text,
    photo_similarity_label text,
    service_items text[] NOT NULL DEFAULT '{}',
    evidence_count integer NOT NULL DEFAULT 0 CHECK (evidence_count BETWEEN 0 AND 9),
    has_verified_evidence boolean NOT NULL DEFAULT false CHECK (NOT has_verified_evidence OR evidence_count > 0),
    pinned boolean NOT NULL DEFAULT false,
    review_status text NOT NULL DEFAULT 'PENDING_REVIEW' CHECK (review_status IN ('PENDING_REVIEW','APPROVED','REJECTED')),
    compliance_status text NOT NULL DEFAULT 'PENDING' CHECK (compliance_status IN ('PENDING','VERIFIED','REVOKED')),
    rejection_reason text,
    published_at timestamptz,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(), created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT now(), modified_by text NOT NULL DEFAULT 'system',
    FOREIGN KEY (city_code, listing_id) REFERENCES listing(city_code, id),
    CHECK ((review_status = 'APPROVED') = (compliance_status IN ('VERIFIED','REVOKED'))),
    CHECK ((compliance_status = 'VERIFIED') = (published_at IS NOT NULL)),
    CHECK ((review_status = 'REJECTED') = (rejection_reason IS NOT NULL)),
    CHECK (rejection_reason IS NULL OR char_length(btrim(rejection_reason)) BETWEEN 1 AND 1000)
);
CREATE INDEX report_public_listing_idx ON report
    (city_code, listing_id, review_status, compliance_status, pinned DESC, published_at DESC, id DESC);
CREATE INDEX report_author_idx ON report(author_user_id, created_at DESC, id DESC);

CREATE TABLE report_evidence (
    report_id uuid NOT NULL REFERENCES report(id),
    media_asset_id uuid NOT NULL UNIQUE REFERENCES media_asset(id),
    sort_order integer NOT NULL CHECK (sort_order BETWEEN 0 AND 8),
    created_at timestamptz NOT NULL,
    PRIMARY KEY(report_id, media_asset_id), UNIQUE(report_id, sort_order)
);

-- 决策流水独立追加。乐观锁更新聚合根时，不触发对子记录的删除重建。
CREATE TABLE report_review_event (
    id uuid PRIMARY KEY,
    report_id uuid NOT NULL REFERENCES report(id),
    reviewer_user_id uuid NOT NULL,
    decision text NOT NULL CHECK (decision IN ('APPROVE','REJECT','REVOKE_COMPLIANCE')),
    compliance_verified boolean NOT NULL,
    evidence_verified boolean NOT NULL,
    reason text,
    occurred_at timestamptz NOT NULL,
    CHECK ((decision = 'APPROVE') = compliance_verified),
    CHECK (decision = 'APPROVE' OR (reason IS NOT NULL AND btrim(reason) <> '' AND NOT evidence_verified))
);
CREATE INDEX report_decisions_idx ON report_review_event(report_id, occurred_at, id);
