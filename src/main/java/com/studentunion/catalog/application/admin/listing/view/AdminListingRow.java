package com.studentunion.catalog.application.admin.listing.view;

import java.time.Instant;
import java.util.UUID;

/**
 * 工作台分页摘要携带当前版本，跨页顺序由最近修改时间及标识稳定确定。
 *
 * @param id 档案的稳定标识，展示编号变更后仍指向同一档案
 * @param cityCode 档案所属城市代码，与展示编号共同确定公开导航目标
 * @param districtId 档案所在行政区的标识，须与档案归属同城
 * @param displayCode 档案在所属城市当前使用的展示编号，用于生成详情路径
 * @param stageName 档案对外展示的花名
 * @param landmark 供访客辨认位置的公开地标文案
 * @param availabilityStatus 档案的营业状态，与发布和合规核验分别维护
 * @param publishStatus 工作台记录的发布状态，区分草稿、已发布及已撤下
 * @param complianceStatus 档案本版资料的合规核验结论，决定能否发布
 * @param modifiedAt 后台最近一次保存档案的 UTC 时刻，供工作台按修订顺序分页
 * @param version 当前聚合的持久化版本，客户端修订同一对象时以此值校验并发更新
 */
public record AdminListingRow(
        UUID id,
        String cityCode,
        UUID districtId,
        String displayCode,
        String stageName,
        String landmark,
        String availabilityStatus,
        String publishStatus,
        String complianceStatus,
        Instant modifiedAt,
        long version) {
}
