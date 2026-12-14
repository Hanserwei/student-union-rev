package com.studentunion.catalog.application.bundle;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ContentTooLargeException;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 一行只有一个拒绝计数。把可独立判定的问题合并为一条回执，不拦截取消及基础设施故障。 */
final class BundleChecks {
    private final Set<String> issues = new LinkedHashSet<>();

    <T> Optional<T> read(Supplier<T> check) {
        try {
            return Optional.of(check.get());
        } catch (BusinessException | ResourceNotFoundException | ContentTooLargeException
                | IllegalArgumentException failure) {
            issues.add(reason(failure));
            return Optional.empty();
        }
    }

    boolean valid() { return issues.isEmpty(); }

    void requireValid() {
        if (!issues.isEmpty())
            throw new BusinessException(String.join("；", issues));
    }

    /** 数据库约束冲突按行拒绝，其他异常保留任务中心的取消及失败语义。 */
    static String reason(RuntimeException failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof DuplicateKeyException)
                return "同城编号或历史别名冲突，已跳过";
            if (cause instanceof DataIntegrityViolationException)
                return "档案或关联记录不符合数据完整性约束，已跳过";
        }
        if (!(failure instanceof BusinessException || failure instanceof ContentTooLargeException
                || failure instanceof ResourceNotFoundException || failure instanceof IllegalArgumentException))
            throw failure;
        // URI 和 Currency 的 JDK 异常可能带有原始输入，应只展示领域层可公开的中文提示。
        String message = failure.getMessage();
        if (failure instanceof IllegalArgumentException && (message == null || message.isBlank()
                || Character.UnicodeScript.of(message.codePointAt(0)) != Character.UnicodeScript.HAN))
            return "字段格式错误，请核对币种代码、日期和 HTTPS 链接";
        return Objects.requireNonNullElse(message, "不符合清单要求");
    }
}
