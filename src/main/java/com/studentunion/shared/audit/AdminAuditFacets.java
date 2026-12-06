package com.studentunion.shared.audit;

import java.util.List;

/** 同一审计快照中已出现的模块、动作和目标类型，各列表分别去重并升序排列。 */
public record AdminAuditFacets(List<String> modules, List<String> actions, List<String> targetTypes) {}
