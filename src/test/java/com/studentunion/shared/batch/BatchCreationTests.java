package com.studentunion.shared.batch;

import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("按请求编码匹配的批量创建回执")
class BatchCreationTests {
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final BatchExecutionSupport batches = new BatchExecutionSupport(manager);

    static Stream<List<String>> invalidCodes() {
        return Stream.of(List.of(), List.of("a", "b", "a"), List.of("a", "  "), Arrays.asList("a", null), codes(51));
    }

    @ParameterizedTest
    @MethodSource("invalidCodes")
    @DisplayName("目标数量或任一编码无效时在开启首个事务前拒绝整批")
    void rejectsBeforeCreation(List<String> codes) {
        assertThatThrownBy(() -> batches.create(codes, code -> code, code -> 0L)).isInstanceOf(BusinessException.class);

        verifyNoInteractions(manager);
    }

    @Test
    @DisplayName("恰好五十项时按编码顺序返回实际新版本，单项冲突后继续创建")
    void createsUpToLimit() {
        when(manager.getTransaction(any())).thenAnswer(_ -> new SimpleTransactionStatus());

        BatchOperationResult result = batches.create(codes(50), code -> code, code -> {
            if (code.equals("1")) throw new ConflictException("编码已存在");
            return 3L;
        });

        assertThat(result.succeededCount()).isEqualTo(49);
        assertThat(result.items()).extracting(BatchItemResult::id).containsExactlyElementsOf(codes(50));
        assertThat(result.items().get(1).errorCode()).isEqualTo("CONFLICT");
        assertThat(result.items().getLast().version()).isEqualTo(3L);
    }

    private static List<String> codes(int size) {
        return IntStream.range(0, size).mapToObj(Integer::toString).toList();
    }
}
