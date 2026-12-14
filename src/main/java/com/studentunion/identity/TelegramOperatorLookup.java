package com.studentunion.identity;

import java.util.List;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.CityCode;

/** 按当前有效绑定和站内授权解析操作员及通知收件人。收件资格不授予业务写权限。 */
public interface TelegramOperatorLookup {
    /** 按发送者标识实时查询。未绑定、停用或仅持会员角色时返回空。 */
    Optional<TelegramOperator> findActiveOperator(long telegramUserId);

    /** 按当前绑定和角色复核单个收件人。城市为空时仅管理员有资格，否则也允许该城获授权的审核员。 */
    boolean canNotify(long telegramUserId, @Nullable CityCode city);

    /** 返回已绑定的活跃管理员 Telegram 标识，按数值升序去重。 */
    List<Long> activeAdminTelegramUserIds();

    /** 返回全部活跃管理员和在指定城市获授权的活跃审核员的 Telegram 标识，按数值升序去重。 */
    List<Long> activeReviewerTelegramUserIds(CityCode city);
}
