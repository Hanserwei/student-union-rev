package com.studentunion.telegrambot.handler.ops;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.media.api.MediaJobBrief;
import com.studentunion.media.api.MediaOpsPort;
import com.studentunion.media.api.MediaStatsSnapshot;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.system.IncompletePublicationStatus;
import com.studentunion.shared.system.ModulithEventOpsService;
import com.studentunion.shared.system.PublicationMetadata;
import com.studentunion.shared.system.PublicationStats;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotTextFormatter;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackStore;

/** 全站运维面板。只展示服务提供的统计和最小任务元数据，不接触事件正文、凭证或存储地址。 */
@Component
final class OpsPanels {
    static final String EVENTS = "ops.events";
    static final String MEDIA = "ops.media";
    static final String RESUBMIT = "ops.events.resubmit";
    static final String RESUBMIT_FAILED = "ops.events.resubmit_failed";
    static final String RETRY = "ops.media.retry";
    static final String PURGE = "ops.media.purge";

    private static final PageQuery FIRST_FIVE = PageQuery.of(0, 5);
    private static final Duration STALE_AFTER = Duration.ofMinutes(5);

    private final ModulithEventOpsService events;
    private final MediaOpsPort media;
    private final BotCallbackStore callbacks;
    private final ConsoleLinkBuilder links;
    private final Clock clock;

    OpsPanels(ModulithEventOpsService events, MediaOpsPort media, BotCallbackStore callbacks,
            ConsoleLinkBuilder links, Clock clock) {
        this.events = events;
        this.media = media;
        this.callbacks = callbacks;
        this.links = links;
        this.clock = clock;
    }

    /** 已被框架认领的 RESUBMITTED 仍可能停滞，只展示进度，不能再次人工认领。 */
    TelegramText events(TelegramOperator operator) {
        PublicationStats stats = events.stats();
        List<PublicationMetadata> issues = incidents(stats);
        StringBuilder text = new StringBuilder("""
                Modulith 事件健康
                未完成 %d · 失败 %d · 处理中 %d
                停滞超过 5 分钟 %d · 近 24 小时完成 %d

                失败或停滞事件（前 5 条）
                """.formatted(stats.incompleteCount(), stats.failedCount(), stats.processingCount(),
                stats.stalePublishedCount(), stats.completedLast24hCount()));
        List<List<InlineKeyboardButton>> rows = navigation(operator);
        for (int index = 0; index < issues.size(); index++) {
            PublicationMetadata event = issues.get(index);
            String state = event.status() == Status.FAILED ? "失败" : "停滞";
            text.append("%d. %s · %s · %s\n%s\n最近投递 %s · 已尝试 %d 次\n".formatted(
                    index + 1, state, event.status(), BotTextFormatter.truncate(event.eventType(), 120),
                    event.id(), lastAttempt(event), event.completionAttempts()));
            if (event.status() != Status.RESUBMITTED) {
                rows.add(List.of(button(operator, "单条重投 " + (index + 1), action(RESUBMIT, event.id()))));
            }
        }
        if (issues.isEmpty()) {
            text.append("暂无失败或停滞事件。");
        }
        rows.add(List.of(button(operator, "重投全部失败事件", action(RESUBMIT_FAILED, null))));
        return panel(text, rows, "events");
    }

    /** 失败任务按媒体端口的更新时间倒序展示，回调只需任务 UUID。 */
    TelegramText media(TelegramOperator operator) {
        MediaStatsSnapshot stats = media.stats(null);
        List<MediaJobBrief> jobs = media.failedJobs(null, FIRST_FIVE).items();
        StringBuilder text = new StringBuilder("""
                私有凭证媒体运维
                待处理 %d · 处理中 %d · 失败 %d
                待销毁资产 · 过期 %d · 孤立 %d
                近 24 小时拒绝访问 %d 次

                失败任务（前 5 条）
                """.formatted(stats.pendingJobCount(), stats.processingJobCount(), stats.failedJobCount(),
                stats.expiredPendingPurgeCount(), stats.orphanPendingPurgeCount(), stats.deniedAccessLast24hCount()));
        List<List<InlineKeyboardButton>> rows = navigation(operator);
        for (int index = 0; index < jobs.size(); index++) {
            MediaJobBrief job = jobs.get(index);
            text.append("%d. %s\n已尝试 %d/%d 次 · 到期 %s\n".formatted(index + 1, job.jobId(),
                    job.attempts(), job.maxAttempts(), job.retentionExpiresAt()));
            rows.add(List.of(button(operator, "重试该失败任务 " + (index + 1), action(RETRY, job.jobId()))));
        }
        if (jobs.isEmpty()) {
            text.append("暂无失败任务。");
        }
        rows.add(List.of(button(operator, "执行过期/孤立凭证分批清理", action(PURGE, null))));
        return panel(text, rows, "media");
    }

    /**
     * 发布列表按初次发布时间升序。存在停滞项时按统计口径过滤后再取前五条，
     * 避免处理中和最近重投的记录占掉名额。只有失败项时直接使用服务端筛选。
     */
    private List<PublicationMetadata> incidents(PublicationStats stats) {
        if (stats.stalePublishedCount() == 0) {
            return stats.failedCount() == 0
                    ? List.of()
                    : events.incomplete(IncompletePublicationStatus.FAILED, null, null, FIRST_FIVE).items();
        }
        Instant cutoff = clock.instant().minus(STALE_AFTER);
        long limit = Math.min(FIRST_FIVE.size(), stats.stalePublishedCount() + stats.failedCount());
        List<PublicationMetadata> result = new ArrayList<>();
        for (int index = 0; (long) index * PageQuery.MAX_SIZE <= PageQuery.MAX_OFFSET; index++) {
            PageResult<PublicationMetadata> page = events.incomplete(null, null, null,
                    PageQuery.of(index, PageQuery.MAX_SIZE));
            for (PublicationMetadata event : page.items()) {
                boolean waiting = event.status() == Status.PUBLISHED || event.status() == Status.RESUBMITTED;
                if (event.status() == Status.FAILED || waiting && lastAttempt(event).isBefore(cutoff)) {
                    result.add(event);
                    if (result.size() == limit) {
                        return result;
                    }
                }
            }
            if (!page.hasNext()) {
                break;
            }
        }
        return result;
    }

    private static Instant lastAttempt(PublicationMetadata event) {
        return Objects.requireNonNullElse(event.lastResubmissionDate(), event.publicationDate());
    }

    private List<List<InlineKeyboardButton>> navigation(TelegramOperator operator) {
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();
        rows.add(List.of(button(operator, "事件健康", action(EVENTS, null)),
                button(operator, "媒体运维", action(MEDIA, null))));
        return rows;
    }

    private static BotCallbackAction action(String type, @Nullable UUID id) {
        ObjectNode payload = JsonNodeFactory.instance.objectNode();
        if (id != null) {
            payload.put("id", id.toString());
        }
        return new BotCallbackAction(type, payload, null, null);
    }

    private InlineKeyboardButton button(TelegramOperator operator, String label, BotCallbackAction action) {
        return new InlineKeyboardButton(label, callbacks.issue(operator, action), null);
    }

    private TelegramText panel(StringBuilder text, List<List<InlineKeyboardButton>> rows, String path) {
        links.link("admin", "ops", path)
                .ifPresent(url -> rows.add(List.of(new InlineKeyboardButton("前往管理台", null, url))));
        return new TelegramText(text.toString(), null, new InlineKeyboardMarkup(rows));
    }
}
