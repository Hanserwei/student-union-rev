package com.studentunion.region;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ExternalUrl;

/** 启用站点的公开快照，客服链接由站点运营配置，可为空。 */
public record CitySummary(String cityCode, String name, String siteDomain, @Nullable String supportContactUrl) {

    /** 对从数据库读取的客服链接执行与写入时相同的协议约束。 */
    public CitySummary {
        if (supportContactUrl != null) {
            supportContactUrl = new ExternalUrl(supportContactUrl).value();
        }
    }
}
