package com.studentunion.content.domain.faq;

import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.content.domain.EditorialText;
import com.studentunion.content.domain.PublishStatus;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.jdbc.AuditedAggregate;

/** 全站或分城问答，updatedAt 记录官方解答的修订时间。 */
@Table("faq_item")
public final class FaqItem extends AuditedAggregate {
    @Id
    private final UUID id;
    private final @Nullable CityCode cityCode;
    private String question;
    private String category;
    private String[] keywords;
    private String answer;
    private int sortOrder;
    private PublishStatus publishStatus;
    private Instant updatedAt;

    /** 分类可以是空字符串，关键词可以是空数组，二者都参与已发布问答的检索。 */
    public FaqItem(UUID id, @Nullable CityCode cityCode, String question, String answer, int sortOrder,
            PublishStatus publishStatus, Instant updatedAt, String category, String[] keywords) {
        String checkedCategory = category.strip();
        String[] checkedKeywords = Arrays.stream(keywords).map(EditorialText::required).distinct()
                .toArray(String[]::new);

        this.id = Objects.requireNonNull(id, "缺少问答标识");
        this.cityCode = cityCode;
        this.question = EditorialText.required(question);
        this.answer = EditorialText.body(answer);
        this.sortOrder = EditorialText.order(sortOrder);
        this.publishStatus = Objects.requireNonNull(publishStatus, "缺少发布状态");
        this.updatedAt = Objects.requireNonNull(updatedAt, "缺少解答修订时间");
        this.category = checkedCategory;
        this.keywords = checkedKeywords;
    }

    /** 以新的官方答复替换旧版本，并使条目回到待发布的草稿状态。 */
    public void reviseAnswer(String revised, Instant at) {
        String checkedAnswer = EditorialText.body(revised);
        updatedAt = Objects.requireNonNull(at, "缺少解答修订时间");
        answer = checkedAnswer;
        publishStatus = PublishStatus.DRAFT;
    }

    /** 整包修订分类、检索词及官方解答，沿用同一稿件的标识并刷新业务更新时间。 */
    public void revise(String question, String answer, String category, String[] keywords, @Nullable Integer sortOrder,
            Instant at) {
        String checkedQuestion = EditorialText.required(question);
        String checkedCategory = category.strip();
        String[] checkedKeywords = Arrays.stream(keywords).map(EditorialText::required).distinct()
                .toArray(String[]::new);
        int checkedOrder = sortOrder == null ? this.sortOrder : EditorialText.order(sortOrder);
        reviseAnswer(answer, at);
        this.question = checkedQuestion;
        this.category = checkedCategory;
        this.keywords = checkedKeywords;
        this.sortOrder = checkedOrder;
    }

    /** 开放当前修订版的官方解答。 */
    public void publish() {
        publishStatus = PublishStatus.PUBLISHED;
    }

    /** 将问答退出公开列表及搜索结果。 */
    public void withdraw() {
        publishStatus = PublishStatus.UNPUBLISHED;
    }

    /** 后台以持久化范围校验编辑请求，空城市代表全站内容。 */
    public @Nullable CityCode cityCode() {
        return cityCode;
    }

    /**
     * 核对问答的删除条件，拒绝删除仍在展示的内容。
     * @throws ConflictException 问答已发布
     */
    public void requireDeletable() {
        publishStatus.requireDeletable();
    }

    /** 提供删除前审计快照使用的问答标题。 */
    public String title() {
        return question;
    }

    /** 调整问答展示位置，正文修订时间仍代表最后一次编辑解答的时刻。 */
    public void reorder(int sortOrder) {
        this.sortOrder = EditorialText.order(sortOrder);
    }
}
