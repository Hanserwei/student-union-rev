package com.studentunion.shared.system.resubmission;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.aopalliance.intercept.MethodInvocation;
import org.springframework.modulith.events.EventPublication;
import org.springframework.modulith.events.IncompleteEventPublications;

/** 与一次同步框架重投调用绑定的候选集和确认数；监听器线程不继承管理操作的认领权限。 */
@SuppressWarnings("removal") // 2.2 的此入口支持按标识重投尚未失败的发布，供 B3 运维使用。
final class ManualPublicationBatch {
    static final ScopedValue<ManualPublicationBatch> CURRENT = ScopedValue.newInstance();

    private final Map<UUID, PublicationCandidate> candidates;
    private int accepted;

    ManualPublicationBatch(Collection<PublicationCandidate> candidates) {
        this.candidates = candidates.stream().collect(Collectors.toUnmodifiableMap(PublicationCandidate::id, Function.identity()));
    }

    int dispatch(IncompleteEventPublications publications) {
        if (!candidates.isEmpty()) {
            ScopedValue.where(CURRENT, this).run(() -> publications.resubmitIncompletePublications(this::selected));
        }
        return accepted;
    }

    /** 框架在认领后才惰性解码。先验证选中记录可读取，避免旧载荷的解码异常中断整批并留下假认领。 */
    private boolean selected(EventPublication publication) {
        if (!candidates.containsKey(publication.getIdentifier())) return false;
        try {
            return publication.getEvent() != null;
        } catch (RuntimeException unreadablePayload) {
            // 解析异常可能复述原始载荷。让该发布保留原状态，运维回执只报告可接受的数量。
            return false;
        }
    }

    /** 只确认原仓储实际更新且已提交的行；框架跳过的未知事件类型或已认领记录不会产生成功数。 */
    boolean claim(UUID id, GuardedPublicationClaim claims, MethodInvocation invocation) throws Throwable {
        PublicationCandidate candidate = candidates.get(id);
        if (candidate == null || !claims.tryClaim(candidate, invocation)) {
            return false;
        }
        accepted++;
        return true;
    }
}
