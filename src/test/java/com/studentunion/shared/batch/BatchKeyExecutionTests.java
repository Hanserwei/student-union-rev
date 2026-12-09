package com.studentunion.shared.batch;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import com.studentunion.shared.error.BusinessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("非版本化批次按业务键识别目标")
class BatchKeyExecutionTests {
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final BatchExecutionSupport batches = new BatchExecutionSupport(manager);

    @Test
    @DisplayName("不同载荷映射到同一业务键时首项也不执行")
    void rejectsDuplicateKeyBeforeWork() {
        var writes = new ArrayList<String>();
        assertThatThrownBy(() -> batches.executeByKey(List.of("a1", "b1", "a2"), 3,
                item -> item.substring(0, 1), writes::add)).isInstanceOf(BusinessException.class);

        assertThat(writes).isEmpty();
        verifyNoInteractions(manager);
    }

    @Test
    @DisplayName("观测批次可提交恰好二百项，各项独立提交并在取锁后读取最新已提交状态")
    void acceptsTwoHundredObservations() {
        List<Integer> ids = IntStream.range(0, 200).boxed().toList();
        var writes = new ArrayList<Integer>();
        when(manager.getTransaction(any())).thenAnswer(_ -> new SimpleTransactionStatus());

        BatchOperationResult result = batches.executeByKey(ids, 200, Function.identity(), writes::add);

        assertThat(writes).containsExactlyElementsOf(ids);
        assertThat(result.succeededCount()).isEqualTo(200);
        assertThat(result.items()).allSatisfy(item -> assertThat(item.version()).isNull());
        verify(manager, times(200)).getTransaction(argThat(tx ->
                tx.getPropagationBehavior() == TransactionDefinition.PROPAGATION_REQUIRES_NEW
                && tx.getIsolationLevel() == TransactionDefinition.ISOLATION_READ_COMMITTED));
    }
}
