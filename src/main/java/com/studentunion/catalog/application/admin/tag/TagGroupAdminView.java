package com.studentunion.catalog.application.admin.tag;

import java.util.List;
import java.util.UUID;

/**
 * 含全部下属标签的分组，停用标签仍保留在编辑器中。
 *
 * @param id 标签分组的稳定标识，用于归集所属字典项
 * @param code 标签分组的字典编码
 * @param name 筛选面板中展示的分组名称
 * @param multiSelect 筛选面板是否允许同时选择本组多个标签
 * @param sortOrder 分组的非负展示顺序，数值越小越靠前
 * @param enabled 是否开放本分组，停用后所属标签退出公开筛选
 * @param version 当前聚合的持久化版本，客户端修订同一对象时以此值校验并发更新
 * @param tags 该分组下的运营标签快照，包含停用项
 */
public record TagGroupAdminView(
        UUID id,
        String code,
        String name,
        boolean multiSelect,
        int sortOrder,
        boolean enabled,
        long version,
        List<TagAdminView> tags) {}
