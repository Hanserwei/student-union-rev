package com.studentunion.report.domain;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.report.ReportApprovedEvent;
import com.studentunion.report.domain.form.ReportContent;
import com.studentunion.report.domain.review.ApprovalFinding;
import com.studentunion.report.domain.review.ReportApprovalDecision;
import com.studentunion.report.domain.review.ReportReviewEvent;
import com.studentunion.report.domain.review.ReviewDecision;
import com.studentunion.report.domain.review.ReviewStatus;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ErrorCode;

import static com.studentunion.report.domain.ApprovalSamples.confirmed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

@DisplayName("报告的表单校验与审批状态机")
class ReportTests {

    private static final CityCode CD = new CityCode("cd");
    private static final UUID LISTING = UUID.fromString("98d935c9-8819-4ad4-ac3a-4d7e78c1cb88");
    private static final UUID AUTHOR = UUID.fromString("eef0edcf-58e1-449f-b46a-3cc510b49274");
    private static final UUID REVIEWER = UUID.fromString("b212a0cb-bbdc-4ea6-9867-333f316104fe");
    private static final Instant DECISION_TIME = Instant.parse("2026-11-29T03:00:00Z");
    private static final String BODY = "工作人员提前介绍了当天的安排和集合地点。";

    @Nested
    @DisplayName("提交表单的不变式")
    class Submission {

        @ParameterizedTest
        @ValueSource(strings = {"", "    ", "123456789", " 123456789 "})
        @DisplayName("移除两端空白后正文少于十字即拒绝")
        void rejectsShortBody(String body) {
            assertThatExceptionOfType(BusinessException.class).isThrownBy(() -> content(body, 3, 3, "25-34"))
                    .satisfies(error -> assertThat(error.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        }

        @Test
        @DisplayName("接受五千个 Unicode 字符并规范化两端空白")
        void inclusiveCharacterLimit() {
            String body = "📷".repeat(5000);

            assertThat(content(" " + body + " ", 3, 3, "25-34").experienceText()).isEqualTo(body);
        }

        @Test
        @DisplayName("超过五千字拒绝保存")
        void rejectsLongBody() {
            assertThatExceptionOfType(BusinessException.class)
                    .isThrownBy(() -> content("字".repeat(5001), 5, 5, "25-34"))
                    .satisfies(error -> assertThat(error.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        }

        @ParameterizedTest
        @CsvSource({"0,1", "6,1", "1,0", "1,6"})
        @DisplayName("两项评分均不能超出一星至五星")
        void rejectsInvalidRating(int valueRating, int recommendationRating) {
            assertThatExceptionOfType(BusinessException.class)
                    .isThrownBy(() -> content(BODY, valueRating, recommendationRating, "18-24"))
                    .satisfies(error -> assertThat(error.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "  "})
        @DisplayName("年龄段省略或仅有空白时统一按未填写处理")
        void omitsAge(@Nullable String age) {
            assertThat(content(BODY, 1, 5, age).ageBracket()).isNull();
        }

        @ParameterizedTest
        @ValueSource(strings = {"16-19", "18-24", "25-34", "约三十岁"})
        @DisplayName("年龄段允许历史选项和自填描述，保存时去掉首尾空白")
        void acceptsAgeDescription(String age) {
            assertThat(content(BODY, 1, 5, " " + age + " ").ageBracket()).isEqualTo(age);
        }

        @Test
        @DisplayName("年龄段允许恰好八十个补充平面码点")
        void allowsEightyCodePoints() {
            String age = "🌲".repeat(80);
            assertThat(content(BODY, 1, 5, age).ageBracket()).isEqualTo(age);
        }

        @Test
        @DisplayName("年龄段沿用单行描述的长度上限")
        void limitsAgeDescription() {
            assertThatExceptionOfType(BusinessException.class)
                    .isThrownBy(() -> content(BODY, 1, 5, "🌲".repeat(81)))
                    .satisfies(error -> assertThat(error.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        }

        @ParameterizedTest
        @ValueSource(strings = {"\n", "\r", "\u2028", "\u2029"})
        @DisplayName("年龄段描述中不允许嵌入换行或 Unicode 行与段落分隔符")
        void rejectsMultilineAge(String separator) {
            assertThatExceptionOfType(BusinessException.class)
                    .isThrownBy(() -> content(BODY, 1, 5, "25" + separator + "34"))
                    .satisfies(error -> assertThat(error.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        }

        @ParameterizedTest
        @ValueSource(ints = {0, 9})
        @DisplayName("零至九张凭证的提交均创建待审记录")
        void newSubmission(int count) {
            Report report = submitted(AUTHOR, count);

            assertThat(report.reviewStatus()).isEqualTo(ReviewStatus.PENDING_REVIEW);
            assertThat(report.isPublic()).isFalse();
            assertThat(report.domainEvents()).isEmpty();
        }

        @ParameterizedTest
        @CsvSource({"true,false,true", "true,true,true", "false,true,true", "false,false,false"})
        @DisplayName("审核端可区分游客与匿名会员，同时保留投稿的匿名选择")
        void identifiesGuestWithoutAuthorDetails(boolean guest, boolean anonymous, boolean expectedAnonymous) {
            Report report = Report.submit(CD, LISTING, guest ? null : AUTHOR, anonymous,
                    content(BODY, 4, 4, "25-34"), 0);

            assertThat(report.guestSubmission()).isEqualTo(guest);
            assertThat(report.anonymous()).isEqualTo(expectedAnonymous);
        }

        @ParameterizedTest
        @ValueSource(ints = {-1, 10})
        @DisplayName("负数或超过九张的凭证数不能建立报告")
        void rejectsEvidenceCount(int count) {
            assertThatExceptionOfType(BusinessException.class).isThrownBy(() -> submitted(AUTHOR, count))
                    .satisfies(error -> assertThat(error.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        }
    }

    @Nested
    @DisplayName("人工核验与领域事件")
    class Review {

        @Test
        @DisplayName("仅核验凭证时保持待审且不产生审批事件")
        void requiresCompliance() {
            Report report = submitted(AUTHOR, 1);

            assertThatExceptionOfType(ConflictException.class)
                    .isThrownBy(() -> report.approve(REVIEWER,
                            new ReportApprovalDecision(Set.of(ApprovalFinding.EVIDENCE_VERIFIED), DECISION_TIME, null),
                            DECISION_TIME));
            assertThat(report.reviewStatus()).isEqualTo(ReviewStatus.PENDING_REVIEW);
            assertThat(report.isPublic()).isFalse();
            assertThat(report.domainEvents()).isEmpty();
        }

        @Test
        @DisplayName("未提供凭证的报告不能标记凭证已核验")
        void cannotVerifyMissingEvidence() {
            Report report = submitted(AUTHOR, 0);

            assertThatExceptionOfType(ConflictException.class)
                    .isThrownBy(() -> report.approve(REVIEWER,
                            confirmed(DECISION_TIME, null, ApprovalFinding.EVIDENCE_VERIFIED), DECISION_TIME));
            assertThat(report.domainEvents()).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        @DisplayName("通过审核生成私有决策和一次包含完整公开事实的事件，游客作者为空")
        void approvalEvents(boolean guest) {
            UUID author = guest ? null : AUTHOR;
            Report report = submitted(author, guest ? 0 : 1);

            ReportApprovalDecision approval = guest
                    ? confirmed(DECISION_TIME, null)
                    : confirmed(DECISION_TIME, null, ApprovalFinding.EVIDENCE_VERIFIED);
            ReportReviewEvent decision = report.approve(REVIEWER, approval, DECISION_TIME);

            assertThat(report.isPublic()).isTrue();
            assertThat(report.reviewStatus()).isEqualTo(ReviewStatus.APPROVED);
            assertThat(report.domainEvents()).hasSize(2).contains(decision);
            assertThat(decision.reviewerUserId()).isEqualTo(REVIEWER);
            assertThat(decision.decision()).isEqualTo(ReviewDecision.APPROVE);
            assertThat(report.domainEvents()).filteredOn(ReportApprovedEvent.class::isInstance)
                    .singleElement().isInstanceOfSatisfying(ReportApprovedEvent.class, approved -> {
                        assertThat(approved.eventId()).isNotNull().isNotEqualTo(decision.id());
                        assertThat(approved.occurredAt()).isEqualTo(DECISION_TIME);
                        assertThat(approved.reportId()).isEqualTo(report.id());
                        assertThat(approved.cityCode()).isEqualTo(CD);
                        assertThat(approved.listingId()).isEqualTo(LISTING);
                        assertThat(approved.authorUserId()).isEqualTo(author);
                        assertThat(approved.hasVerifiedEvidence()).isEqualTo(!guest);
                        assertThat(approved.publishedAt()).isEqualTo(DECISION_TIME);
                    });
        }

        @Test
        @DisplayName("重复审批不能为同一报告再次产生奖励事件")
        void refusesRepeatedApproval() {
            Report report = submitted(AUTHOR, 0);
            report.approve(REVIEWER, confirmed(DECISION_TIME, null), DECISION_TIME);
            report.clearEvents();

            assertThatExceptionOfType(ConflictException.class)
                    .isThrownBy(() -> report.approve(REVIEWER, confirmed(DECISION_TIME, null),
                            DECISION_TIME.plusSeconds(60)));
            assertThat(report.domainEvents()).isEmpty();
        }

        @Test
        @DisplayName("驳回时仅记录原因和审核决策，保持非公开")
        void rejection() {
            Report report = submitted(AUTHOR, 0);

            ReportReviewEvent decision = report.reject(REVIEWER, "  授权资料不完整  ", DECISION_TIME);

            assertThat(report.reviewStatus()).isEqualTo(ReviewStatus.REJECTED);
            assertThat(report.isPublic()).isFalse();
            assertThat(report.domainEvents()).containsExactly(decision);
            assertThat(decision.decision()).isEqualTo(ReviewDecision.REJECT);
            assertThat(decision.reason()).isEqualTo("授权资料不完整");
        }

        @Test
        @DisplayName("授权撤回后立即退出公开范围并保留撤销决策")
        void revocation() {
            Report report = submitted(AUTHOR, 1);
            report.approve(REVIEWER, confirmed(DECISION_TIME, null, ApprovalFinding.EVIDENCE_VERIFIED), DECISION_TIME);
            report.clearEvents();
            Instant revokedAt = DECISION_TIME.plusSeconds(100);

            ReportReviewEvent decision = report.revokeCompliance(REVIEWER, "授权撤回", revokedAt);

            assertThat(report.isPublic()).isFalse();
            assertThat(report.domainEvents()).containsExactly(decision);
            assertThat(decision.decision()).isEqualTo(ReviewDecision.REVOKE_COMPLIANCE);
            assertThat(decision.complianceVerified()).isFalse();
            assertThat(decision.occurredAt()).isEqualTo(revokedAt);
        }
    }

    private static Report submitted(@Nullable UUID author, int evidenceCount) {
        return Report.submit(CD, LISTING, author, false, content(BODY, 4, 4, "25-34"), evidenceCount);
    }

    private static ReportContent content(String body, int valueRating, int recommendationRating, @Nullable String age) {
        return new ReportContent(body, valueRating, recommendationRating, null, age, null, null, List.of(), null);
    }
}
