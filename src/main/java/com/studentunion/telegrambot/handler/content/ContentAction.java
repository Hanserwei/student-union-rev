package com.studentunion.telegrambot.handler.content;

import java.util.List;
import java.util.UUID;

import com.studentunion.content.api.ContentChangeSnapshot;
import com.studentunion.content.api.ContentItemBrief;
import com.studentunion.content.api.ContentOpsPort;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.telegrambot.state.BotCallbackAction;

/** 按钮固定展示时的操作意图。即使状态已变，也不能重新取反后覆盖其他管理员的修改。 */
enum ContentAction {
    /** 通知展示还受时间窗约束，启停只修改开关。 */
    ENABLE_NOTICE("启用"),
    /** 停用通知保留已配置的起止时间。 */
    DISABLE_NOTICE("停用"),
    /** 公告发布或下架不改变置顶标记。 */
    PUBLISH_ANNOUNCEMENT("发布"),
    /** 下架使原播报批次失效，保留置顶标记。 */
    UNPUBLISH_ANNOUNCEMENT("下架"),
    /** 置顶顺序由后台在稿件所属范围内分配。 */
    PIN("置顶"),
    /** 取消置顶保留发布状态和生效时间。 */
    UNPIN("取消置顶"),
    /** 娱乐文章的发布动作独立于精选状态。 */
    PUBLISH_ENTERTAINMENT("发布"),
    /** 下架保留精选标记。 */
    UNPUBLISH_ENTERTAINMENT("下架"),
    /** 精选以文章标识定位，无需传递城市筛选参数。 */
    FEATURE("精选"),
    /** 取消精选不改变文章发布时间或发布状态。 */
    UNFEATURE("取消精选");

    private final String label;

    ContentAction(String label) {
        this.label = label;
    }

    static List<ContentAction> available(String command, ContentItemBrief item) {
        boolean published = "PUBLISHED".equals(item.publishStatus());
        return switch (command) {
            case "notices" -> List.of(Boolean.TRUE.equals(item.enabled()) ? DISABLE_NOTICE : ENABLE_NOTICE);
            case "announcements" -> List.of(published ? UNPUBLISH_ANNOUNCEMENT : PUBLISH_ANNOUNCEMENT,
                    Boolean.TRUE.equals(item.pinned()) ? UNPIN : PIN);
            case "entertainments" -> List.of(published ? UNPUBLISH_ENTERTAINMENT : PUBLISH_ENTERTAINMENT,
                    Boolean.TRUE.equals(item.featured()) ? UNFEATURE : FEATURE);
            default -> throw new BusinessException("未知的内容类型");
        };
    }

    /** 写入使用稿件实际城市而非列表筛选条件，全站稿件按标识及版本定位。 */
    ContentChangeSnapshot apply(ContentOpsPort content, BotCallbackAction button) {
        UUID id = UUID.fromString(button.payload().required("id").asString());
        String city = button.payload().path("city").asString(null);
        Long version = button.expectedVersion();
        if (version == null) {
            throw new BusinessException("按钮版本已失效，请刷新列表");
        }
        return switch (this) {
            case ENABLE_NOTICE, DISABLE_NOTICE -> content.setNoticeEnabled(id, city, version, this == ENABLE_NOTICE);
            case PUBLISH_ANNOUNCEMENT -> content.publishAnnouncement(id, city, version);
            case UNPUBLISH_ANNOUNCEMENT -> content.unpublishAnnouncement(id, city, version);
            case PIN, UNPIN -> content.pinAnnouncement(id, city, version, this == PIN);
            case PUBLISH_ENTERTAINMENT -> content.publishEntertainment(id, city, version);
            case UNPUBLISH_ENTERTAINMENT -> content.unpublishEntertainment(id, city, version);
            case FEATURE, UNFEATURE -> content.featureEntertainment(id, version, this == FEATURE);
        };
    }

    String label() {
        return label;
    }
}
