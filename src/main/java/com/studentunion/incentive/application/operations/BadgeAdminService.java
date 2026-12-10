package com.studentunion.incentive.application.operations;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.incentive.application.IncentiveAudit;
import com.studentunion.incentive.application.operations.view.IncentiveConfigRevision;
import com.studentunion.incentive.domain.badge.BadgePolicy;
import com.studentunion.incentive.domain.badge.BadgePolicyRepository;
import com.studentunion.incentive.domain.badge.BadgeRevision;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 全部级别共用有序行锁，任何并发修订都在上一次提交后的完整阶梯上校验。 */
@Service
public class BadgeAdminService {
    private final BadgePolicyRepository badges;
    private final IncentiveConfigAudit audit;

    BadgeAdminService(BadgePolicyRepository badges, IncentiveConfigAudit audit) {
        this.badges = badges;
        this.audit = audit;
    }

    /** 替换指定级别配置，同时保留会员端使用的固定编码和等级。 */
    @Transactional
    public IncentiveConfigRevision revise(String code, BadgeRevision revision, long version) {
        List<BadgePolicy> ladder = badges.lockLadder();
        BadgePolicy target = ladder.stream().filter(item -> item.code().equals(code)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("徽章不存在"));
        target.revise(revision, version, ladder);
        BadgePolicy saved = badges.save(target);
        return audit.record(IncentiveAudit.BADGE_UPDATED, code, saved.version(),
                Map.of("version", saved.version(), "tierLevel", saved.tierLevel(), "enabled", revision.enabled()));
    }
}
