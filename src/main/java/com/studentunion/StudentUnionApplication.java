package com.studentunion;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/**
 * Student Union 模块化单体的启动入口，统一启用组件与配置属性发现。
 */
// 身份认证由 identity 提供的服务端校验端口接入，避免自动配置生成开发用用户和默认密码。
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
public class StudentUnionApplication {

    /**
     * 依据当前 Profile 和部署配置启动 Spring Boot 应用。
     *
     * @param args 命令行启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(StudentUnionApplication.class, args);
    }
}
