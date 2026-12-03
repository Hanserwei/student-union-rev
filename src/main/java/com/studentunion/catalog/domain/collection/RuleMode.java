package com.studentunion.catalog.domain.collection;

/** 专区确定成员的来源。 */
public enum RuleMode {
    /** 按标签规则命中。 */
    TAG_RULE,
    /** 由运营人员逐条选入。 */
    MANUAL,
    /** 合并两种来源并按档案去重。 */
    HYBRID
}
