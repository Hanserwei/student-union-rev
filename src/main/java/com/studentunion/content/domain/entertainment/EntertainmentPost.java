package com.studentunion.content.domain.entertainment;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Embedded;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.content.domain.EditorialArticle;
import com.studentunion.content.domain.Publication;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.jdbc.AuditedAggregate;

/** 分城娱乐文章聚合，精选推荐与普通列表使用互斥的展示位置。 */
@Table("entertainment_post")
public final class EntertainmentPost extends AuditedAggregate {
    @Id private final UUID id;
    private final CityCode cityCode;
    private EntertainmentCategory category;
    @Embedded(onEmpty = Embedded.OnEmpty.USE_EMPTY)
    private EditorialArticle article;
    private boolean featured;
    @Embedded(onEmpty = Embedded.OnEmpty.USE_EMPTY)
    private Publication publication;
    @MappedCollection(idColumn = "post_id", keyColumn = "sort_order")
    private List<EntertainmentMedia> media;
    @MappedCollection(idColumn = "post_id", keyColumn = "sort_order")
    private List<EntertainmentLink> externalLinks;

    /** 娱乐栏目按城市配置，聚合拥有媒体与跳转目标的展示顺序。 */
    public EntertainmentPost(UUID id, CityCode cityCode, EntertainmentCategory category, EditorialArticle article,
            boolean featured, Publication publication, List<EntertainmentMedia> media,
            List<EntertainmentLink> externalLinks) {
        this.id = Objects.requireNonNull(id, "缺少娱乐文章标识");
        this.cityCode = Objects.requireNonNull(cityCode, "缺少栏目所属城市");
        revise(category, article, featured, media, externalLinks);
        this.publication = Objects.requireNonNull(publication, "缺少发布计划");
    }

    /** 修订同一文章的稿件、精选位置、媒体和导航；所有从属资料通过校验后一起回到草稿。 */
    public void revise(EntertainmentCategory category, EditorialArticle article, boolean featured,
            List<EntertainmentMedia> media, List<EntertainmentLink> externalLinks) {
        Objects.requireNonNull(category, "缺少栏目分类");
        Objects.requireNonNull(article, "缺少文章");
        List<EntertainmentMedia> checkedMedia = List.copyOf(media);
        List<EntertainmentLink> checkedLinks = List.copyOf(externalLinks);

        this.category = category;
        this.article = article;
        this.featured = featured;
        this.media = checkedMedia;
        this.externalLinks = checkedLinks;
        publication = Publication.draft();
    }

    /** 安排文章的公开起始时刻。 */
    public void publish(Instant start) {
        publication = Publication.startingAt(start);
    }

    /** 从精选与普通列表同时移除文章。 */
    public void withdraw() {
        publication = publication.withdrawn();
    }

    /** 后台以持久化范围校验编辑请求，空城市代表全站内容。 */
    public CityCode cityCode() {
        return cityCode;
    }

    /**
     * 核对娱乐文章的删除条件，拒绝删除仍在展示的内容。
     * @throws ConflictException 文章已发布
     */
    public void requireDeletable() {
        publication.publishStatus().requireDeletable();
    }

    /** 提供删除前审计快照使用的娱乐文章标题。 */
    public String title() {
        return article.title();
    }

    /** 单独调整推荐位置，保留文章的发布安排。 */
    public void feature(boolean featured) {
        this.featured = featured;
    }
}
