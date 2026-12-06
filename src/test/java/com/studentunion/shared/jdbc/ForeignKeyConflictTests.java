package com.studentunion.shared.jdbc;

import java.sql.SQLException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import com.studentunion.shared.error.ConflictException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("删除时的 PostgreSQL 外键冲突")
class ForeignKeyConflictTests {
    @Test
    @DisplayName("逐层解包 23503，只公开业务提示")
    void mapsWrappedForeignKey() {
        var failure = new IllegalStateException(new DataIntegrityViolationException("数据库写入失败",
                new SQLException("外键约束详情", "23503")));

        assertThatThrownBy(() -> ForeignKeyConflict.run(() -> { throw failure; }, "仍有关联数据"))
                .isInstanceOf(ConflictException.class).hasMessage("仍有关联数据");
    }

    @Test
    @DisplayName("非外键完整性错误交回统一异常处理")
    void preservesOtherDatabaseFailures() {
        var failure = new DataIntegrityViolationException("检查约束", new SQLException("未知约束", "23514"));

        assertThatThrownBy(() -> ForeignKeyConflict.run(() -> { throw failure; }, "仍有关联数据"))
                .isSameAs(failure);
    }
}
