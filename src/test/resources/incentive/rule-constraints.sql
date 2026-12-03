-- 每个用例在独立回滚事务中从有效状态出发，仅改变正在检查的一项约束。
INSERT INTO incentive_activity (id,title,summary,body,starts_at,ends_at,publish_status)
VALUES (gen_random_uuid(),'测试活动','摘要','正文',now(),now()+interval '1 hour','PUBLISHED');

INSERT INTO incentive_task (id,code,title,description,target_value,reward_points,reward_reputation)
VALUES (gen_random_uuid(),'FIRST','任务甲','说明',1,1,1),
       (gen_random_uuid(),'SECOND','任务乙','说明',2,5,0);
INSERT INTO user_task_progress (user_id,task_id,current_value,status)
SELECT gen_random_uuid(),id,0,'IN_PROGRESS' FROM incentive_task WHERE code='FIRST';

INSERT INTO speech_daily_stat (stat_date,user_id,message_count,synced_at)
VALUES (current_date,gen_random_uuid(),10,now());
INSERT INTO speech_daily_ranking (stat_date,user_id,rank_position,message_count,reward_points,settlement_status,settled_at)
VALUES (current_date-1,gen_random_uuid(),1,20,100,'SETTLED',now()),
       (current_date-1,gen_random_uuid(),2,10,50,'SETTLED',now());
