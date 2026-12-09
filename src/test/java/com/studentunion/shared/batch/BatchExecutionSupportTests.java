package com.studentunion.shared.batch;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.error.ResourceNotFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("共享批量写事务")
class BatchExecutionSupportTests {
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final BatchExecutionSupport batches = new BatchExecutionSupport(manager);

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidTargets")
    @DisplayName("无效目标列表在首个事务前以 400 业务异常拒绝")
    void rejectsWholeRequest(List<VersionedTarget<String>> items) {
        assertThatThrownBy(() -> batches.execute(items, (id, version) -> version))
                .isInstanceOf(BusinessException.class);

        verifyNoInteractions(manager);
    }

    static Stream<Named<List<VersionedTarget<String>>>> invalidTargets() {
        return Stream.of(Named.of("空列表", List.of()), Named.of("超过 100 项", targets(101)),
                Named.of("列表末尾为空项", Arrays.asList(target("a"), null)),
                Named.of("相同标识携带不同版本", List.of(target("a"), new VersionedTarget<>("a", 9L))),
                Named.of("缺少标识", List.of(new VersionedTarget<>(null, 1L))),
                Named.of("缺少版本", List.of(new VersionedTarget<>("a", null))),
                Named.of("版本为负", List.of(new VersionedTarget<>("a", -1L))));
    }

    @Test
    @DisplayName("恰好 100 个不同目标时全部提交")
    void acceptsUpperBound() {
        List<VersionedTarget<String>> items = targets(100);
        when(manager.getTransaction(any())).thenAnswer(_ -> new SimpleTransactionStatus());

        BatchOperationResult result = batches.execute(items, (id, version) -> version + 1);

        assertThat(result.succeededCount()).isEqualTo(100);
        assertThat(result.failedCount()).isZero();
    }

    @Test
    @DisplayName("404 和乐观锁冲突各自回滚，两侧成功项各自提交并按原顺序返回")
    void isolatesTransactions() {
        var first = new SimpleTransactionStatus();
        var missing = new SimpleTransactionStatus();
        var stale = new SimpleTransactionStatus();
        var last = new SimpleTransactionStatus();
        when(manager.getTransaction(any())).thenReturn(first, missing, stale, last);

        BatchOperationResult result = batches.execute(List.of(target("z"), target("b"), target("c"), target("a")),
                (id, version) -> switch (id) {
                    case "b" -> throw new ResourceNotFoundException("范围内没有该目标");
                    case "c" -> throw new OptimisticLockingFailureException("内部版本诊断");
                    default -> version + 1;
                });

        assertThat(result.totalCount()).isEqualTo(4);
        assertThat(result.succeededCount()).isEqualTo(2);
        assertThat(result.failedCount()).isEqualTo(2);
        assertThat(result.items()).extracting(BatchItemResult::id).containsExactly("z", "b", "c", "a");
        assertThat(result.items().getFirst()).isEqualTo(BatchItemResult.succeeded("z", 2L));
        assertThat(result.items().get(1)).isEqualTo(BatchItemResult.failed("b", ErrorCode.RESOURCE_NOT_FOUND, "范围内没有该目标"));
        assertThat(result.items().get(2).errorCode()).isEqualTo("CONFLICT");
        assertThat(result.items().getLast()).isEqualTo(BatchItemResult.succeeded("a", 2L));
        verify(manager, times(4)).getTransaction(argThat(definition ->
                definition.getPropagationBehavior() == TransactionDefinition.PROPAGATION_REQUIRES_NEW));
        verify(manager).commit(first);
        verify(manager).rollback(missing);
        verify(manager).rollback(stale);
        verify(manager).commit(last);
    }

    @Test
    @DisplayName("提交时暴露的外键冲突仍计入该项，后续目标可成功")
    void foreignKeyAtCommit() {
        var blocked = new SimpleTransactionStatus();
        when(manager.getTransaction(any())).thenReturn(blocked, new SimpleTransactionStatus());
        doThrow(new DataIntegrityViolationException("内部 SQL", new SQLException("约束名称", "23503")))
                .when(manager).commit(blocked);

        BatchOperationResult result = batches.execute(List.of(target("a"), target("b")), (id, version) -> version + 1);

        assertThat(result.items().getFirst().errorCode()).isEqualTo("CONFLICT");
        assertThat(result.items().getFirst().detail()).contains("引用").doesNotContain("内部 SQL", "约束名称");
        assertThat(result.items().getLast()).isEqualTo(BatchItemResult.succeeded("b", 2L));
    }

    @Test
    @DisplayName("仓储包装的数据完整性异常返回可公开的冲突说明")
    void nestedIntegrityFailure() {
        when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        BatchOperationResult result = batches.execute(List.of(target("a")), (id, version) -> {
            throw new IllegalStateException("仓储动作", new DataIntegrityViolationException("内部约束名称"));
        });

        assertThat(result.items().getFirst().errorCode()).isEqualTo("CONFLICT");
        assertThat(result.items().getFirst().detail()).doesNotContain("内部约束名称");
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("未知异常保留带追踪标识的服务端调用栈，日志与回执均屏蔽原始消息")
    void redactsUnexpectedFailure(CapturedOutput output) {
        when(manager.getTransaction(any())).thenAnswer(_ -> new SimpleTransactionStatus());

        BatchOperationResult result = batches.execute(List.of(target("a"), target("b")), (id, version) -> {
            if (id.equals("a")) throw new IllegalStateException("内部审核文本");
            return version + 1;
        });

        assertThat(result.items().getFirst().errorCode()).isEqualTo("INTERNAL_ERROR");
        assertThat(result.items().getFirst().detail()).doesNotContain("内部审核文本", "IllegalStateException");
        assertThat(output.getAll()).containsPattern("traceId=[a-f0-9-]{36}")
                .contains("IllegalStateException", "BatchExecutionSupportTests.java:").doesNotContain("内部审核文本");
        assertThat(result.items().getLast().status()).isEqualTo(BatchItemStatus.SUCCEEDED);
    }

    private static List<VersionedTarget<String>> targets(int size) {
        return IntStream.range(0, size).mapToObj(i -> target(Integer.toString(i))).toList();
    }

    private static VersionedTarget<String> target(String id) {
        return new VersionedTarget<>(id, 1L);
    }
}
