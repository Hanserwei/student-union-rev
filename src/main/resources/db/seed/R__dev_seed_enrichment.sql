-- 为已有联调样本补充经授权公开的展示值。
UPDATE listing SET height_cm=168, weight_description='约 56 kg',
    public_verified_on=(compliance_verified_at AT TIME ZONE 'UTC')::date
WHERE id='20000000-0000-0000-0000-000000000001';
UPDATE faq_item SET category='站点使用',keywords=ARRAY['地区','导航']
WHERE id='42000000-0000-0000-0000-000000000001';
