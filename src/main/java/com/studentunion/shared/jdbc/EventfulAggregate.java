package com.studentunion.shared.jdbc;

import java.util.ArrayList;
import java.util.List;

import org.springframework.data.annotation.Transient;
import org.springframework.data.domain.AfterDomainEventPublication;
import org.springframework.data.domain.DomainEvents;

import com.studentunion.shared.domain.DomainEvent;

/** 只由聚合登记领域事实。Spring Data 保存成功后在原事务内发布，事务回滚同时撤销投递登记。 */
public abstract class EventfulAggregate extends AuditedAggregate {
    @Transient
    private final List<DomainEvent> events = new ArrayList<>();

    /** 聚合完成状态转换后记录不可变快照，后续编辑不得改变事件内容。 */
    protected final void registerEvent(DomainEvent event) {
        events.add(event);
    }

    /** 返回本次保存应投递的事件，未发生转换时为空。 */
    @DomainEvents
    public final List<DomainEvent> domainEvents() {
        return List.copyOf(events);
    }

    /** 仓储完成本轮发布后清空，防止同一聚合实例后续保存重复投递。 */
    @AfterDomainEventPublication
    public final void clearEvents() {
        events.clear();
    }
}
