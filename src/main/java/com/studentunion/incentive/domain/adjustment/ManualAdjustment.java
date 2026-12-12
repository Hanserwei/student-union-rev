package com.studentunion.incentive.domain.adjustment;

import java.util.Objects;
import java.util.regex.Pattern;

import com.studentunion.shared.domain.OperationReason;
import com.studentunion.shared.error.BusinessException;

/**
 * 会员的一次人工订正。键按原值比较，原因只保留可向会员和审计员展示的文本。
 *
 * @param kind 本次人工订正的账本，POINTS 调整可用积分，REPUTATION 调整信誉
 * @param direction 本次订正方向，CREDIT 增加余额，DEBIT 扣减余额
 * @param amount 本次订正的正整数金额，按选定账本计为积分点数或信誉点数
 * @param idempotencyKey 人工订正的全局请求键，1 至 80 个字符，禁止空白键及控制字符
 * @param reason 供会员账单和后台审计使用的订正原因，非空白且最多 500 个字符，敏感内容会隐去
 */
public record ManualAdjustment(
        AdjustmentKind kind,
        AdjustmentDirection direction,
        long amount,
        String idempotencyKey,
        String reason) {

    private static final Pattern SENSITIVE_REASON = Pattern.compile(
            "(?i)password|passwd|token|secret|bearer|cookie|authorization|密码|令牌|密钥|"
                    + "[@/\\\\{}]|[0-9]{7,}|[a-z0-9_-]{24,}");

    /**
     * 阻止控制字符进入数据库键，且避免运营人员误填的凭据、地址和联系方式进入会员账单。
     * @throws BusinessException 金额、幂等键或原因超出业务输入边界
     */
    public ManualAdjustment {
        Objects.requireNonNull(kind, "请选择调账账本");
        Objects.requireNonNull(direction, "请选择调账方向");
        if (amount <= 0) {
            throw new BusinessException("调账金额必须为正数");
        }
        if (idempotencyKey.isBlank() || idempotencyKey.length() > 80
                || idempotencyKey.chars().anyMatch(Character::isISOControl)) {
            throw new BusinessException("幂等键须为 1 至 80 个字符且不能含控制字符");
        }
        if (!OperationReason.valid(reason)) {
            throw new BusinessException("调账原因须为 1 至 500 个字符");
        }
        reason = SENSITIVE_REASON.matcher(reason).find()
                ? "运营核账（详情已隐去）"
                : reason.replaceAll("[\\p{Cc}\\p{Zl}\\p{Zp}]", " ").strip();
        if (reason.isEmpty()) {
            throw new BusinessException("调账原因不能为空");
        }
    }

    /** 使用专属命名空间，以免人工提交的键被解释成邀请、竞拍等系统事实。 */
    public String journalKey() {
        return "manual-adj:" + idempotencyKey;
    }
}
