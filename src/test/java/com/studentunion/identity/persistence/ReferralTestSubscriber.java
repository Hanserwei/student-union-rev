package com.studentunion.identity.persistence;

import org.springframework.transaction.event.TransactionalEventListener;

import com.studentunion.identity.ReferralQualifiedEvent;

/** 仅在持久化测试注册消费者，使 Modulith 在原业务事务登记发布记录。 */
class ReferralTestSubscriber {
    @TransactionalEventListener
    void receive(ReferralQualifiedEvent event) {
        // 资格的登记和消费回执由 Modulith 完成，测试不引入下一阶段的奖励副作用。
    }
}
