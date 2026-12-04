package com.studentunion.shared.system.resubmission;

import java.util.UUID;

import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.aop.Advisor;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.NameMatchMethodPointcut;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Role;
import org.springframework.core.Ordered;
import org.springframework.modulith.events.core.EventPublicationRepository;

/** 为手工重投缩短锁区间；若将发布行锁持有到监听器调用结束，其 REQUIRES_NEW 状态更新会被自身阻塞。 */
@Configuration(proxyBeanMethods = false)
class PublicationClaimConfiguration {
    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    static Advisor manualPublicationClaimAdvisor(ObjectProvider<GuardedPublicationClaim> claims) {
        var claim = new NameMatchMethodPointcut();
        claim.setClassFilter(EventPublicationRepository.class::isAssignableFrom);
        claim.setMappedName("markResubmitted");
        MethodInterceptor interceptor = invocation -> {
            if (!ManualPublicationBatch.CURRENT.isBound()) {
                return invocation.proceed();
            }
            UUID id = (UUID) invocation.getArguments()[0];
            return ManualPublicationBatch.CURRENT.get().claim(id, claims.getObject(), invocation);
        };
        var advisor = new DefaultPointcutAdvisor(claim, interceptor);
        // 先建立带复核的短事务，再让仓储自己的 REQUIRED 事务加入，调度器及启动重放按原规则执行。
        advisor.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return advisor;
    }
}
