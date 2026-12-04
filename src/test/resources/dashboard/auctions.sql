INSERT INTO auction_session(id, title, item_description, rules_text, notice_text, starts_at,
                           scheduled_ends_at, effective_ends_at, status, settled_at)
SELECT gen_random_uuid(), title, '标的', '规则', '公告', '2026-03-03 00:00Z',
       ends_at::timestamptz, ends_at::timestamptz, status,
       CASE WHEN status='SETTLED' THEN ends_at::timestamptz END
FROM (VALUES ('候场','SCHEDULED','2026-03-05 00:00Z'), ('开放','ACTIVE','2026-03-04 00:01Z'),
    ('到期','ACTIVE','2026-03-04 00:00Z'), ('已结','SETTLED','2026-03-03 15:00Z'),
    ('取消','CANCELLED','2026-03-03 15:00Z')) a(title, status, ends_at);

INSERT INTO auction_participant_hold(auction_id, user_id, highest_bid_amount, frozen_points,
                                      settlement_state, settled_at)
SELECT a.id, u.id, h.points, CASE WHEN h.state='HELD' THEN h.points ELSE 0 END, h.state,
       CASE WHEN h.state='REFUNDED' THEN '2026-03-03 15:00Z'::timestamptz END
FROM (VALUES ('开放','alice',200,'HELD'), ('到期','bobby',400,'HELD'), ('取消','carol',300,'REFUNDED'))
    h(title, username, points, state)
JOIN auction_session a ON a.title=h.title JOIN user_account u ON u.username=h.username;
