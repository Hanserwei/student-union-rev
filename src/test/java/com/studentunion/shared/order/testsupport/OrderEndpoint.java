package com.studentunion.shared.order.testsupport;

import java.util.UUID;

/**
 * 一种可独立排序的运营资源及其最小合法表单。路径相对管理端，SQL 标识由测试常量指定。
 * @param table 回读序号与版本的聚合表
 * @param resource 创建和编辑路径
 * @param order 批量排序路径
 * @param action 应随批次提交的唯一审计动作
 * @param fields 表单样本，{name} 用于生成不同的业务编码
 * @param scope 排序请求的作用域字段
 */
public record OrderEndpoint(String table, String resource, String order, String action, String fields, String scope) {
    /** 路径内资源使用 UUID，城市使用稳定代码。 */
    public String key() {
        return table.equals("city") ? "code" : "id";
    }

    /** 转为与 PostgreSQL 主键相同的绑定类型。 */
    public Object databaseKey(String id) {
        return table.equals("city") ? id : UUID.fromString(id);
    }

    /** 用于检查独立排序与普通修订读回同一列。 */
    public String orderColumn() {
        return table.equals("announcement") ? "pin_order" : "sort_order";
    }

    @Override
    public String toString() {
        return order;
    }
}
