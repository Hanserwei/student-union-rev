package com.studentunion.content.domain.announcement;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Embedded;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.content.AnnouncementPublishedEvent;
import com.studentunion.content.domain.EditorialArticle;
import com.studentunion.content.domain.EditorialText;
import com.studentunion.content.domain.Publication;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PublicMediaUrl;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.jdbc.EventfulAggregate;

/** 公告聚合，封面和来源信息服务于公开展示，关联编号仅作站内导航。 */
@Table("announcement")
public final class Announcement extends EventfulAggregate {
    private static final Duration NEW_PERIOD = Duration.ofHours(72);

    @Id
    private final UUID id;
    private final @Nullable CityCode cityCode;
    private AnnouncementCategory category;
    @Embedded(onEmpty = Embedded.OnEmpty.USE_EMPTY)
    private EditorialArticle article;
    private @Nullable String thumbnailUrl;
    private String sourceName;
    private @Nullable String sourceAvatarUrl;
    private String[] topics;
    private String[] referencedListingCodes;
    @MappedCollection(idColumn = "announcement_id", keyColumn = "sort_order")
    private List<AnnouncementLink> externalLinks;
    private boolean pinned;
    private int pinOrder;
    @Embedded(onEmpty = Embedded.OnEmpty.USE_EMPTY)
    private Publication publication;
    // 单独的发布批次避免置顶变更使有效预约失效，也能区分同一时刻的两次发布。
    private @Nullable UUID publicationId;

    /** 以不可变快照保存文案、话题、引用和站外导航；置顶顺序从零开始。 */
    public Announcement(UUID id, @Nullable CityCode cityCode, AnnouncementCategory category, EditorialArticle article,
            @Nullable String thumbnailUrl, String sourceName, @Nullable String sourceAvatarUrl, String[] topics,
            String[] referencedListingCodes, List<AnnouncementLink> externalLinks, boolean pinned, int pinOrder,
            Publication publication) {
        this.id = Objects.requireNonNull(id, "缺少公告标识");
        this.cityCode = cityCode;
        reviseArticle(article, topics, referencedListingCodes, externalLinks);
        configureCard(category, thumbnailUrl, sourceName, sourceAvatarUrl, pinned, pinOrder);
        this.publication = Objects.requireNonNull(publication, "缺少发布计划");
    }

    /**
     * 替换稿件和关联资料，保留公告标识与仓储版本。修订后的内容需重新发布。
     * @throws IllegalArgumentException 话题或档案编号为空白
     */
    public void reviseArticle(EditorialArticle article, String[] topics, String[] referencedListingCodes,
            List<AnnouncementLink> externalLinks) {
        Objects.requireNonNull(article, "缺少稿件");
        String[] checkedTopics = Arrays.stream(topics).map(EditorialText::required).toArray(String[]::new);
        String[] checkedCodes = Arrays.stream(referencedListingCodes).map(EditorialText::required)
                .toArray(String[]::new);
        List<AnnouncementLink> checkedLinks = List.copyOf(externalLinks);

        this.article = article;
        this.topics = checkedTopics;
        this.referencedListingCodes = checkedCodes;
        this.externalLinks = checkedLinks;
        publication = Publication.draft();
        publicationId = null;
    }

    /**
     * 修订卡片的来源、类别、置顶位置与封面预览，提交为同一公告的新草稿。
     * @throws IllegalArgumentException 展示顺序为负、来源为空白或图片地址无效
     */
    public void configureCard(AnnouncementCategory category, @Nullable String thumbnailUrl, String sourceName,
            @Nullable String sourceAvatarUrl, @Nullable Boolean pinned, @Nullable Integer pinOrder) {
        Objects.requireNonNull(category, "缺少公告分类");
        EditorialText.required(sourceName);
        String checkedThumbnail = PublicMediaUrl.optional(thumbnailUrl);
        String checkedAvatar = EditorialText.optionalUrl(sourceAvatarUrl);

        repin(Objects.requireNonNullElse(pinned, this.pinned), Objects.requireNonNullElse(pinOrder, this.pinOrder));
        this.category = category;
        this.thumbnailUrl = checkedThumbnail;
        this.sourceName = sourceName;
        this.sourceAvatarUrl = checkedAvatar;
        publication = Publication.draft();
        publicationId = null;
    }

    /**
     * 独立调整置顶位置，保留稿件的发布状态与原生效时间。
     * @throws IllegalArgumentException 置顶顺序为负
     */
    public void repin(boolean pinned, int pinOrder) {
        this.pinOrder = EditorialText.order(pinOrder);
        this.pinned = pinned;
    }

    /** 最近 72 小时从发布时间起算，恰好满 72 小时即移除新公告标记。 */
    public static boolean isNew(Instant publishedAt, Instant now) {
        return !now.isBefore(publishedAt) && publishedAt.isAfter(now.minus(NEW_PERIOD));
    }

    /** 按给定时刻发布，支持预约展示。 */
    public void publish(Instant start) {
        publish(new AnnouncementSchedule(start, start));
    }

    /** 保存当前发布批次并在同一事务中登记预约或即时公告。 */
    public void publish(AnnouncementSchedule schedule) {
        publication = Publication.startingAt(schedule.effectiveAt());
        publicationId = UUID.randomUUID();
        registerEvent(new AnnouncementPublishedEvent(publicationId, id, cityCode, title(),
                schedule.effectiveAt(), schedule.occurredAt()));
    }

    /** 停止公开，并保留发布时间。 */
    public void withdraw() {
        publication = publication.withdrawn();
        publicationId = null;
    }

    /** 后台以持久化范围校验编辑请求，空城市代表全站内容。 */
    public @Nullable CityCode cityCode() {
        return cityCode;
    }

    /**
     * 核对公告的删除条件，拒绝删除仍在展示的内容。
     * @throws ConflictException 公告已发布
     */
    public void requireDeletable() {
        publication.publishStatus().requireDeletable();
    }

    /** 提供删除前审计快照使用的公告标题。 */
    public String title() {
        return article.title();
    }

    /**
     * 在已有置顶集合内调整序号，发布状态及发布时间继续沿用。
     * @throws ConflictException 公告尚未置顶
     */
    public void reorderPinned(int order) {
        if (!pinned) {
            throw new ConflictException("公告尚未置顶，无法调整置顶顺序");
        }
        pinOrder = EditorialText.order(order);
    }

    /** 返回当前卡片序号，取消置顶时可继续沿用。 */
    public int pinOrder() {
        return pinOrder;
    }
}
