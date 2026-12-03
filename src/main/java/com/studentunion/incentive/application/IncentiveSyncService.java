package com.studentunion.incentive.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.identity.TelegramMemberLookup;
import com.studentunion.identity.UserProfileLookup;
import com.studentunion.incentive.application.ranking.SpeechRankingService;
import com.studentunion.incentive.application.task.TaskService;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 把可信采集方提交的累计读数落到有效会员；客户端不能指定奖励、余额或名次。 */
@Service
@Transactional
public class IncentiveSyncService {
    private final TelegramMemberLookup telegram;
    private final UserProfileLookup members;
    private final SpeechRankingService rankings;
    private final TaskService tasks;

    IncentiveSyncService(TelegramMemberLookup telegram, UserProfileLookup members, SpeechRankingService rankings,
            TaskService tasks) {
        this.telegram = telegram;
        this.members = members;
        this.rankings = rankings;
        this.tasks = tasks;
    }

    /** 未绑定账号跳过采样，使采集方可重试同一批已观测的数据。 */
    public void speech(long telegramUserId, LocalDate date, int count, Instant sampledAt) {
        telegram.activeMemberId(telegramUserId).ifPresent(user -> rankings.syncHourly(date, user, count, sampledAt));
    }

    /**
     * 用观测累计值推进指定会员的任务进度，奖励仍由会员领取用例处理。
     * @throws ResourceNotFoundException 无有效会员或对应任务
     */
    public void task(UUID owner, UUID taskId, int count) {
        if (members.findPublicAuthor(owner).isEmpty()) {
            throw new ResourceNotFoundException("会员不存在或已停用");
        }
        tasks.recordProgress(owner, taskId, count);
    }
}
