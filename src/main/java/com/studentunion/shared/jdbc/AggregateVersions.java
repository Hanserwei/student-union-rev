package com.studentunion.shared.jdbc;

import java.util.Objects;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.error.ConflictException;

/** 统一核对运营人员最后读到的聚合版本，仓储保存时仍会对并发更新再次做版本检查。 */
public final class AggregateVersions {
    private AggregateVersions() {}

    /**
     * 新建聚合尚无持久化版本。省略版本或传入零均表示要求创建，全局唯一键同时防止重复插入。
     * @throws ConflictException 请求用既有对象的非零版本执行创建
     */
    public static void requireNew(@Nullable Long expectedVersion) {
        if (expectedVersion != null && expectedVersion != 0) {
            throw new ConflictException("新建对象尚无此版本");
        }
    }

    /**
     * 确保命令基于现行持久化版本。
     * @throws ConflictException 聚合尚未保存或客户端版本已经过时
     */
    public static void require(AuditedAggregate aggregate, long expectedVersion) {
        if (!Objects.equals(aggregate.version(), expectedVersion)) {
            throw new ConflictException("资料版本已变更，请重新读取后再提交");
        }
    }
}
