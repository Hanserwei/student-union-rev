package com.studentunion.region;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ExternalUrl;

/**
 * 启用站点的公开快照，客服链接由站点运营配置，可为空。
 *
 * @param cityCode 标识路由站点的城市代码，由 1–16 个小写 ASCII 字母或数字组成
 * @param name 城市切换面板展示的站点名称
 * @param siteDomain 站点登记的主机名，供客户端展示与使用
 * @param supportContactUrl 站点配置的公开 HTTPS 客服入口，未配置时为空
 */
public record CitySummary(
        String cityCode,
        String name,
        String siteDomain,
        @Nullable String supportContactUrl) {

    /** 对从数据库读取的客服链接执行与写入时相同的协议约束。 */
    public CitySummary {
        if (supportContactUrl != null) {
            supportContactUrl = new ExternalUrl(supportContactUrl).value();
        }
    }
}
