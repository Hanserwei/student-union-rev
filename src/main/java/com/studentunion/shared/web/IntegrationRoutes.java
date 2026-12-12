package com.studentunion.shared.web;

/** 由外部服务直接投递的入口，安全链、城市过滤器与接收端必须匹配同一路径。 */
public final class IntegrationRoutes {
    /** 仅 POST 使用服务间共享密钥认证。 */
    public static final String TELEGRAM_WEBHOOK = "/api/v1/integrations/telegram/webhook";

    private IntegrationRoutes() {
    }
}
