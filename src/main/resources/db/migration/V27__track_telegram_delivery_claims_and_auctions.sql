-- 旧上架卡片没有可复核的场次标识，领取时跳过。场次删除后仍保留投递历史。
-- 领取代次独立于远端尝试次数，本地限流延期后同一次数可再次领取。
ALTER TABLE telegram_bot_delivery
    ADD COLUMN auction_id uuid,
    ADD COLUMN claim_id uuid;
