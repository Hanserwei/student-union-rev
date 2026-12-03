CREATE TABLE reviewer_city_grant (
    user_id uuid NOT NULL REFERENCES user_account(id) ON DELETE CASCADE,
    city_code varchar(16) NOT NULL REFERENCES city(code),
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by text NOT NULL DEFAULT 'system',
    PRIMARY KEY (user_id, city_code)
);

CREATE INDEX reviewer_city_grant_city_user_idx ON reviewer_city_grant(city_code, user_id);
