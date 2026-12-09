package com.studentunion.shared.batch;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;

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
    /** 常规管理操作的单批目标上限。 */
    public static final int MAX_BATCH_SIZE = 100;
    /** 新建目标还需逐项分配组内序号，每批最多创建 50 项。 */
    public static final int MAX_CREATE_SIZE = 50;

    private static final Logger log = LoggerFactory.getLogger(BatchExecutionSupport.class);
    private final TransactionTemplate transaction;

    /** 独立事务使当前项的回滚及提交冲突均不会撤销其他目标的成功写入。 */
    public BatchExecutionSupport(PlatformTransactionManager manager) {
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        // 单条用例加入这里开启的事务。等待治理锁、账户锁后，下一条 SQL 须能看到前一事务的提交。
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /**
     * 完成整批预检后调用单条应用服务，返回每次提交后的版本或失败原因。
     * @param items 同一操作的有序目标，各标识仅可出现一次
     * @param operation 接收目标及已读版本，返回仓储保存的新版本；目标已删除时返回空
     * @throws BusinessException 批量大小、目标或版本不合法，在首个业务事务前拒绝整批
     */
    public <K> BatchOperationResult execute(List<VersionedTarget<K>> items, BiFunction<K, Long, @Nullable Long> operation) {
        return run(items, MAX_BATCH_SIZE, item -> {
            if (item.id() == null || item.expectedVersion() == null || item.expectedVersion() < 0) {
                throw new BusinessException("每项须提供目标标识和非负版本");
            }
            return item.id();
        }, item -> operation.apply(item.id(), item.expectedVersion()));
    }

    /**
     * 按请求编码关联新建回执。调用方提供单条创建用例并返回实际写入的版本。
     * @param items 单次请求中的有序新建条目
     * @param code 提取批内唯一的业务编码，在执行写入前核对整批
     * @param operation 在独立事务中创建一个目标并返回已保存的版本
     * @return 按输入顺序返回每个编码的提交结果
     * @throws BusinessException 编码为空白、重复或目标数量不在 1–50 之间
     */
    public <T> BatchOperationResult create(List<T> items, Function<T, String> code, ToLongFunction<T> operation) {
        return run(items, MAX_CREATE_SIZE, item -> {
            String id = code.apply(item);
            if (id == null || id.isBlank()) {
                throw new BusinessException("每项须提供非空白编码");
            }
            return id;
        }, item -> operation.applyAsLong(item));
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

    /**
     * 按稳定业务标识预检并逐项提交无需回传聚合版本的命令。
     * @param items 按执行顺序排列的目标或观测值
     * @param limit 该用例每次请求允许的最大项数
     * @param key 提取批内唯一且有稳定文本表示的标识
     * @param operation 在目标的独立事务内调用单条用例
     * @return 按执行顺序返回提交结果，版本为空
     * @throws BusinessException 目标数量越界、目标或标识为空、标识重复
     */
    public <T, K> BatchOperationResult executeByKey(List<T> items, int limit, Function<T, K> key,
            Consumer<T> operation) {
        return run(items, limit, key, item -> {
            operation.accept(item);
            return null;
        });
    }

    /** 先固定所有标识与执行顺序，防止末尾的重复项在前序事务提交后才被发现。 */
    private <T, K> BatchOperationResult run(List<T> items, int limit, Function<T, K> key,
            Function<T, @Nullable Long> operation) {
        if (items == null || items.isEmpty() || items.size() > limit) {
            throw new BusinessException("每批须提交 1 至 " + limit + " 个目标");
        }
        var targets = new LinkedHashMap<K, T>();
        for (T item : items) {
            if (item == null) {
                throw new BusinessException("批量操作包含空项");
            }
            K id = key.apply(item);
            if (id == null) {
                throw new BusinessException("每项须提供目标标识");
            }
            if (targets.putIfAbsent(id, item) != null) {
                throw new BusinessException("批量操作包含重复的目标标识");
            }
        }

        var results = new ArrayList<BatchItemResult>(targets.size());
        int succeeded = 0;
        for (Map.Entry<K, T> entry : targets.entrySet()) {
            BatchItemResult result = executeItem(entry.getKey().toString(), () -> operation.apply(entry.getValue()));
            results.add(result);
            if (result.status() == BatchItemStatus.SUCCEEDED) {
                succeeded++;
            }
        }
        return new BatchOperationResult(results.size(), succeeded, results.size() - succeeded, results);
    }

    private BatchItemResult executeItem(String id, Supplier<@Nullable Long> operation) {
        // 在 execute 外翻译异常，使事务管理器先回滚，也能捕获提交时才暴露的约束冲突。
        try {
            Long saved = transaction.execute(status -> operation.get());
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
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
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
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            stack.append(cause.getClass().getName()).append('\n');
            for (StackTraceElement frame : cause.getStackTrace()) {
                stack.append("\tat ").append(frame).append('\n');
            }
        }
        log.error("批量操作单项失败，traceId={}\n{}", RequestIdFilter.currentOrNew(), stack);
    }
}
