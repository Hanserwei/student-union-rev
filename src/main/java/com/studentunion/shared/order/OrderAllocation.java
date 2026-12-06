package com.studentunion.shared.order;

import java.util.function.IntSupplier;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.shared.error.ConflictException;

/** 将同一展示列表的并发末尾追加串行化，作用域键由业务服务根据资源及其归属生成。 */
@Component
public class OrderAllocation {
    private final JdbcClient jdbc;

    OrderAllocation(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * 显式序号沿用客户端值。省略时先持有作用域事务锁，再以新的 READ COMMITTED 语句读取最大值，
     * 使空列表和已有列表中的并发追加都能看到前一笔提交。空集的最大值约定为 -1。
     * @throws ConflictException 当前最大序号已达整数上限
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int resolve(@Nullable Integer supplied, String scope, IntSupplier maximum) {
        if (supplied != null) {
            return supplied;
        }
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(?, 49277))")
                .param(scope).query((row, index) -> true).single();
        return after(maximum.getAsInt());
    }

    /** 返回紧随最大序号的位置；整数空间耗尽时需先重排列表。 */
    public static int after(int maximum) {
        if (maximum == Integer.MAX_VALUE) {
            throw new ConflictException("展示序号已达上限，请先重排");
        }
        // 旧版激励配置曾允许负序号；仅有历史负值时，新的列表位置从零起算。
        return Math.max(-1, maximum) + 1;
    }
}
