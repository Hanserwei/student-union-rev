package com.studentunion.region.domain;

import java.net.URI;
import java.util.Locale;
import java.util.Objects;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.ExternalUrl;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.jdbc.AuditedAggregate;

/** 独立站点的写入边界，停用后该城市退出地区面板及业务读取范围。 */
@Table("city")
public final class City extends AuditedAggregate {

    @Id private final CityCode code;
    private String name;
    private String siteDomain;
    private @Nullable String supportContactUrl;
    private boolean enabled;
    private int sortOrder;

    /**
     * 建立站点配置并校验可对外打开的客服链接。
     * @throws IllegalArgumentException 名称为空白、域名无效、排序为负或客服链接不安全
     */
    public City(CityCode code, String name, String siteDomain, @Nullable String supportContactUrl,
            boolean enabled, int sortOrder) {
        this.code = Objects.requireNonNull(code, "城市代码不能为空");
        configure(name, siteDomain, supportContactUrl);
        this.enabled = enabled;
        this.sortOrder = RegionFields.order(sortOrder);
    }

    /**
     * 更新城市的站点资料，持久化标识与行政区归属保持稳定。
     * @throws IllegalArgumentException 名称、站点域名或客服链接无效
     */
    public void configure(String name, String siteDomain, @Nullable String supportContactUrl) {
        RegionFields.required(name);
        Objects.requireNonNull(siteDomain, "站点域名不能为空");
        ExternalUrl site = new ExternalUrl("https://" + siteDomain);
        if (!siteDomain.equals(URI.create(site.value()).getHost())) {
            throw new IllegalArgumentException("站点域名只接受主机名");
        }
        @Nullable String safeContact = supportContactUrl == null ? null : new ExternalUrl(supportContactUrl).value();
        this.name = name;
        // 主机名按请求路由的规则归一化，数据库唯一键才能裁决不同拼写的并发创建。
        String host = siteDomain.toLowerCase(Locale.ROOT);
        this.siteDomain = host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
        this.supportContactUrl = safeContact;
    }

    /** 返回站点路由与域名唯一约束共同使用的规范主机名。 */
    public String siteDomain() {
        return siteDomain;
    }

    /** 更新站点对公众的可见性。 */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** 调整切换面板中的位置，越小越靠前。 */
    public void reorder(int sortOrder) {
        this.sortOrder = RegionFields.order(sortOrder);
    }

    /** @throws ConflictException 仍在使用的城市须先停用再删除 */
    public void requireDisabledForDeletion() {
        if (enabled) {
            throw new ConflictException("请先停用城市再删除");
        }
    }
}
