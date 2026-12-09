package com.studentunion.incentive.persistence;

import java.util.UUID;

import com.studentunion.shared.batch.testsupport.AdminBatchHttp;

/** 为真实批量 HTTP 请求预置已提交的会员和任务，使后续独立事务能读取它们。 */
abstract class IncentiveBatchHttp extends AdminBatchHttp {
    UUID member(boolean active) {
        UUID id = UUID.randomUUID();
        String code = id.toString().replace("-", "");
        jdbc.sql("INSERT INTO user_account(id,username,display_name,invite_code,status) VALUES (?,?,'会员',upper(?),?)")
                .params(id, code, code, active ? "ACTIVE" : "SUSPENDED").update();
        return id;
    }

    UUID task(boolean enabled) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO incentive_task(id,code,title,description,target_value,reward_points,reward_reputation,enabled)
                VALUES (?,?,'任务','累计完成量',3,1,0,?)
                """).params(id, id.toString(), enabled).update();
        return id;
    }
}
