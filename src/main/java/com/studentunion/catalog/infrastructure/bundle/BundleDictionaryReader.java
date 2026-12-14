package com.studentunion.catalog.infrastructure.bundle;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 资料包的全站标签字典。只在初始化事务内访问，逐条档案复用已构建的索引。 */
@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class BundleDictionaryReader {
    private final JdbcClient jdbc;

    BundleDictionaryReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 并发补缺在首次读取前串行，锁随字典事务提交释放，预检无需调用。 */
    public void lockForCreation() {
        jdbc.sql("SELECT pg_advisory_xact_lock(19546, 0)").query((rs, index) -> true).single();
    }

    /** 返回本次任务独占的编码索引，调用方可追加模拟或实际新建的标签组。 */
    public Map<String, UUID> groupIds() {
        Map<String, UUID> ids = new HashMap<>();
        jdbc.sql("SELECT id, code FROM tag_group").query(row -> {
            ids.put(row.getString("code"), row.getObject("id", UUID.class));
        });
        return ids;
    }

    /** 逐项填充全站编码与组内名称索引，避免为大字典额外保留完整结果列表。 */
    public void readTags(Consumer<BundleTag> receiver) {
        jdbc.sql("""
                SELECT t.id, g.code AS group_code, t.code, t.name FROM tag t JOIN tag_group g ON g.id = t.group_id
                """).query(row -> {
            receiver.accept(new BundleTag(row.getObject("id", UUID.class), row.getString("group_code"),
                    row.getString("code"), row.getString("name")));
        });
    }
}
