-- V3 的首个表级 CHECK 同时约束年龄和核验记录。仅移除对年龄的依赖，保留核验人与时间要求。
ALTER TABLE listing
    DROP CONSTRAINT listing_age_check,
    DROP CONSTRAINT listing_check,
    ADD CONSTRAINT listing_age_nonnegative CHECK (age >= 0),
    ADD CONSTRAINT listing_verification_metadata CHECK (
        compliance_status <> 'VERIFIED' OR (
            compliance_verified_at IS NOT NULL
            AND compliance_verified_by IS NOT NULL
            AND btrim(compliance_verified_by) <> ''
        )
    );

-- 原有选项可直接作为展示文本保留，未填写的报告无需写入占位值。
ALTER TABLE report
    ALTER COLUMN age_bracket DROP NOT NULL,
    DROP CONSTRAINT report_age_bracket_check,
    ADD CONSTRAINT report_age_bracket_label CHECK (
        char_length(age_bracket) BETWEEN 1 AND 80
        AND btrim(age_bracket) <> ''
        AND age_bracket COLLATE "pg_c_utf8" !~ '[[:cntrl:]]'
    );
