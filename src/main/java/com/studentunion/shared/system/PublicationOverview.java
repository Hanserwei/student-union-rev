package com.studentunion.shared.system;

import java.util.List;

/**
 * 同一采样时刻的事件运维摘要，只提供元数据。
 * @param stats 未完成队列与最近一天投递统计
 * @param incidents 最早发布的至多五条失败或停滞事件，按发布时间和标识升序
 */
public record PublicationOverview(PublicationStats stats, List<PublicationMetadata> incidents) {
    /** 固化已选中的异常顺序，便于操作员逐条核对按钮和队列位置。 */
    public PublicationOverview {
        incidents = List.copyOf(incidents);
    }
}
