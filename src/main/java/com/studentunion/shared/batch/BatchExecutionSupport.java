package com.studentunion.shared.batch;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.DomainException;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.jdbc.ForeignKeyConflict;
import com.studentunion.shared.web.trace.RequestIdFilter;

/** 在当前请求线程按序执行单条用例，沿用操作者、城市及审计追踪上下文。 */
@Component
public final class BatchExecutionSupport {
    /** 每个请求最多占用的单项写事务数。 */
    public static final int MAX_BATCH_SIZE = 100;

    private static final Logger log = LoggerFactory.getLogger(BatchExecutionSupport.class);
    private final TransactionTemplate transaction;

    /** 独立事务使当前项的回滚及提交冲突均不会撤销其他目标的成功写入。 */
    public BatchExecutionSupport(PlatformTransactionManager manager) {
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * 完成整批预检后调用单条应用服务，返回每次提交后的版本或失败原因。
     * @param items 同一操作的有序目标，各标识仅可出现一次
     * @param operation 接收目标及已读版本，返回仓储保存的新版本；目标已删除时返回空
     * @throws BusinessException 批量大小、目标或版本不合法，在首个业务事务前拒绝整批
     */
    public <K> BatchOperationResult execute(List<VersionedTarget<K>> items, BiFunction<K, Long, @Nullable Long> operation) {
        List<VersionedTarget<K>> targets = checkedTargets(items);
        var results = new ArrayList<BatchItemResult>(targets.size());
        int succeeded = 0;
        for (VersionedTarget<K> item : targets) {
            BatchItemResult result = executeItem(item, operation);
            results.add(result);
            if (result.status() == BatchItemStatus.SUCCEEDED) {
                succeeded++;
            }
        }
        return new BatchOperationResult(results.size(), succeeded, results.size() - succeeded, results);
    }

    /**
     * 以相同预检和事务边界执行删除，成功回执的版本为空。
     * @throws BusinessException 输入未通过整批预检
     */
    public <K> BatchOperationResult delete(List<VersionedTarget<K>> items, BiConsumer<K, Long> operation) {
        return execute(items, (id, version) -> {
            operation.accept(id, version);
            return null;
        });
    }

    /** 固定已校验的顺序，使业务回调持有的原始列表无法再影响待执行目标。 */
    private static <K> List<VersionedTarget<K>> checkedTargets(List<VersionedTarget<K>> items) {
        if (items == null || items.isEmpty() || items.size() > MAX_BATCH_SIZE) {
            throw new BusinessException("每批须提交 1 至 " + MAX_BATCH_SIZE + " 个目标");
        }
        var ids = new HashSet<K>();
        var targets = new ArrayList<VersionedTarget<K>>(items.size());
        for (VersionedTarget<K> item : items) {
            if (item == null || item.id() == null || item.expectedVersion() == null || item.expectedVersion() < 0) {
                throw new BusinessException("每项须提供目标标识和非负版本");
            }
            if (!ids.add(item.id())) {
                throw new BusinessException("批量操作包含重复的目标标识");
            }
            targets.add(item);
        }
        return targets;
    }

    private <K> BatchItemResult executeItem(VersionedTarget<K> item, BiFunction<K, Long, @Nullable Long> operation) {
        String id = item.id().toString();
        // 在 execute 外翻译异常，使事务管理器先回滚，也能捕获提交时才暴露的约束冲突。
        try {
            @Nullable Long saved = transaction.execute(status -> operation.apply(item.id(), item.expectedVersion()));
            return BatchItemResult.succeeded(id, saved);
        } catch (DomainException failure) {
            return BatchItemResult.failed(id, failure.code(), Objects.requireNonNull(failure.getMessage()));
        } catch (RuntimeException failure) {
            return infrastructureFailure(id, failure);
        }
    }

    /** 仓储与事务提交可有多层异常包装，数据库约束名、SQL 和业务参数均留在响应之外。 */
    private static BatchItemResult infrastructureFailure(String id, RuntimeException failure) {
        if (ForeignKeyConflict.isForeignKeyViolation(failure)) {
            return BatchItemResult.failed(id, ErrorCode.CONFLICT, "目标与关联记录存在引用约束冲突");
        }
        for (@Nullable Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConcurrencyFailureException) {
                return BatchItemResult.failed(id, ErrorCode.CONFLICT, "记录发生并发修改，请重新读取后再提交");
            }
            if (cause instanceof DataIntegrityViolationException) {
                return BatchItemResult.failed(id, ErrorCode.CONFLICT, "数据完整性约束冲突，请核对目标状态");
            }
        }
        logUnexpected(failure);
        return BatchItemResult.failed(id, ErrorCode.INTERNAL_ERROR, "服务端未能完成该项操作");
    }

    /** 异常消息可能携带 SQL 参数或审核材料。日志保留追踪标识、异常类型及各层调用栈供排障。 */
    private static void logUnexpected(Throwable failure) {
        var stack = new StringBuilder();
        for (@Nullable Throwable cause = failure; cause != null; cause = cause.getCause()) {
            stack.append(cause.getClass().getName()).append('\n');
            for (StackTraceElement frame : cause.getStackTrace()) {
                stack.append("\tat ").append(frame).append('\n');
            }
        }
        log.error("批量操作单项失败，traceId={}\n{}", RequestIdFilter.currentOrNew(), stack);
    }
}
