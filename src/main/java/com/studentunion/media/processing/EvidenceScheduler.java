package com.studentunion.media.processing;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** 每轮限制处理数量，过期资料即使尚未物理销毁也会被审核查询按时间拒绝。 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "app.media.lifecycle.enabled", havingValue = "true", matchIfMissing = true)
class EvidenceScheduler {
    private final EvidenceLifecycle lifecycle;

    EvidenceScheduler(EvidenceLifecycle lifecycle) {
        this.lifecycle = lifecycle;
    }

    @Scheduled(initialDelayString = "${app.media.lifecycle.scan-delay:PT10S}",
            fixedDelayString = "${app.media.lifecycle.scan-delay:PT10S}")
    void scan() {
        for (int i = 0; i < 20 && lifecycle.purgeNext(); i++) {
            // 每份材料分别提交事务，保证失败恢复时可以从上次进度续跑。
        }
        for (int i = 0; i < 20 && lifecycle.purgeNextOrphan(); i++) {
            // 单独预留孤立上传的配额，持续积压的过期队列不会挤占本轮清理。
        }
        for (int i = 0; i < 20 && lifecycle.processNext(); i++) {
            // 队列空时立即结束本轮。
        }
    }
}
