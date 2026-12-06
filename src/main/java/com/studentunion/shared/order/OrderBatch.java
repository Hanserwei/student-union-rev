package com.studentunion.shared.order;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.ObjIntConsumer;
import java.util.function.UnaryOperator;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;
import com.studentunion.shared.jdbc.AuditedAggregate;

/** 独立聚合的排序协议。调用方在业务事务内限定读取范围、保存聚合并写入一条审计。 */
public final class OrderBatch {
    private OrderBatch() {}

    /**
     * 先核对整批的归属，再校验版本和执行业务重排。返回各标识保存后的版本。
     * 按稳定主键顺序保存，使顺序相反的并发拖拽以相同顺序取得行锁。
     * @throws BusinessException 列表为空、标识重复或排序参数无效
     * @throws ResourceNotFoundException 业务查询在指定范围内找不到某项
     * @throws ConflictException 已读版本过期或聚合状态不允许重排
     */
    public static <K extends Comparable<? super K>, A extends AuditedAggregate> Map<K, Long> apply(
            List<? extends VersionedOrder<K>> items, Function<K, A> findInScope,
            ObjIntConsumer<A> reorder, UnaryOperator<A> save) {
        if (items.isEmpty()) {
            throw new BusinessException("排序列表不能为空");
        }
        var commands = new TreeMap<K, VersionedOrder<K>>();
        for (VersionedOrder<K> item : items) {
            if (item == null || item.key() == null || item.sortOrder() < 0 || item.expectedVersion() < 0) {
                throw new BusinessException("排序项须提供标识、非负序号与版本");
            }
            if (commands.putIfAbsent(item.key(), item) != null) {
                throw new BusinessException("排序列表包含重复标识");
            }
        }
        Map<K, A> aggregates = new HashMap<>();
        commands.keySet().forEach(key -> aggregates.put(key, findInScope.apply(key)));

        Map<K, Long> versions = new HashMap<>();
        commands.forEach((key, item) -> {
            A aggregate = aggregates.get(key);
            AggregateVersions.require(aggregate, item.expectedVersion());
            reorder.accept(aggregate, item.sortOrder());
            versions.put(key, Objects.requireNonNull(save.apply(aggregate).version()));
        });
        return versions;
    }

    /** 提供本批写入的数量及逐项指令，审计记录器另行核验允许留存的字段。 */
    public static Map<String, ?> auditDetails(List<? extends VersionedOrder<?>> items) {
        return Map.of("reorderedCount", items.size(), "orders", items);
    }
}
