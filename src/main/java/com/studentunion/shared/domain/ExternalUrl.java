package com.studentunion.shared.domain;

import java.net.URI;
import java.util.Objects;

/**
 * 允许客户端打开的绝对 HTTPS 链接。主机须可解析为 URI 主机，禁止嵌入身份凭据。
 *
 * @param value 含合法主机的绝对 HTTPS 地址，保留路径、查询和片段，禁止嵌入用户凭据
 */
public record ExternalUrl(String value) {

    /**
     * 保留原始路径、查询和片段，以免重编码改变目标地址。
     * @throws IllegalArgumentException 链接格式、协议、端口或身份信息不符合公开外链约束
     */
    public ExternalUrl {
        URI uri = URI.create(Objects.requireNonNull(value, "外链不能为空"));
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || uri.getRawUserInfo() != null || uri.getRawAuthority().endsWith(":")
                || uri.getPort() == 0 || uri.getPort() > 65535) {
            throw new IllegalArgumentException("外链必须是具有合法主机与端口且不含身份凭据的 HTTPS URL");
        }
    }
}
