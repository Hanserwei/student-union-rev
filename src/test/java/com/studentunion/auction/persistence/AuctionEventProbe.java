package com.studentunion.auction.persistence;

import java.util.ArrayList;
import java.util.List;

import org.springframework.transaction.event.TransactionalEventListener;

import com.studentunion.shared.domain.DomainEvent;

/** 仅在事务测试中注册，借助提交后监听器观察真实投递，避免把事务内发布误判为对外可见。 */
class AuctionEventProbe {
    private final List<DomainEvent> committed = new ArrayList<>();

    @TransactionalEventListener
    void onCommit(DomainEvent event) {
        committed.add(event);
    }

    List<DomainEvent> committed() {
        return List.copyOf(committed);
    }

    void reset() {
        committed.clear();
    }
}
