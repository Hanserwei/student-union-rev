package com.studentunion.content.application.admin;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.IntSupplier;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import com.studentunion.content.application.admin.view.ContentRevision;
import com.studentunion.region.RegionQueryPort;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;
import com.studentunion.shared.jdbc.AuditedAggregate;
import com.studentunion.shared.order.OrderAllocation;
import com.studentunion.shared.order.OrderBatch;
import com.studentunion.shared.order.OrderItem;
import com.studentunion.shared.security.CurrentUserResolver;

/** 内容编辑共用的城市、时钟与审计约束。审计只留存必要的稿件标识与操作快照。 */
@Component
public class ContentEditContext {
    private final RegionQueryPort regions;
    private final Clock clock;
    private final AdminAuditRecorder audit;
    private final CurrentUserResolver actors;
    private final OrderAllocation orders;

    ContentEditContext(RegionQueryPort regions, Clock clock, AdminAuditRecorder audit, CurrentUserResolver actors,
            OrderAllocation orders) {
        this.regions = regions;
        this.clock = clock;
        this.audit = audit;
        this.actors = actors;
        this.orders = orders;
    }

    @Nullable CityCode city(@Nullable String code) {
        if (code == null) {
            return null;
        }
        CityCode city = new CityCode(code);
        if (!regions.cityExists(city)) {
            throw new ResourceNotFoundException("稿件所属城市不存在");
        }
        return city;
    }

    void editing(AuditedAggregate aggregate, @Nullable CityCode stored, @Nullable String code, @Nullable Long version) {
        if (!Objects.equals(stored, city(code))) {
            throw new ResourceNotFoundException("稿件不属于指定范围");
        }
        requireVersion(aggregate, version);
    }

    void changing(AuditedAggregate aggregate, @Nullable CityCode stored, @Nullable String code, long version) {
        if (code != null && !new CityCode(code).equals(stored)) {
            throw new ResourceNotFoundException("稿件不属于指定范围");
        }
        AggregateVersions.require(aggregate, version);
    }

    private static void requireVersion(AuditedAggregate aggregate, @Nullable Long expected) {
        if (expected == null) {
            throw new IllegalArgumentException("修改稿件必须提供 expectedVersion");
        }
        AggregateVersions.require(aggregate, expected);
    }

    Instant now() {
        return clock.instant();
    }

    ContentRevision recorded(UUID id, @Nullable CityCode city, String target, String action, AuditedAggregate saved) {
        long version = Objects.requireNonNull(saved.version(), "仓储未返回稿件版本");
        audit.record(actors.resolve(), "content", action, target, id.toString(), city, null, Map.of("version", version));
        return new ContentRevision(id, version);
    }

    void recordDeletion(UUID id, @Nullable CityCode city, String target, String title, long version, String reason) {
        audit.record(actors.resolve(), "content", target + "_DELETED", target, id.toString(), city, reason,
                Map.of("version", version, "title", title));
    }

    /** 空城市和每个已登记城市分别分配末尾位置。 */
    int position(@Nullable Integer supplied, String target, @Nullable CityCode city, IntSupplier maximum) {
        return orders.resolve(supplied, "content:" + target + ":" + (city == null ? "" : city.value()), maximum);
    }

    /** 一批稿件只写一条带逐项明细的审计，回执按请求顺序对应到各自的新版本。 */
    List<ContentRevision> reordered(String target, String action, @Nullable CityCode city, List<OrderItem> items,
            Map<UUID, Long> versions) {
        audit.record(actors.resolve(), "content", action, target, city == null ? "global" : city.value(), city,
                null, OrderBatch.auditDetails(items));
        return items.stream().map(item -> new ContentRevision(item.id(), versions.get(item.id()))).toList();
    }
}
