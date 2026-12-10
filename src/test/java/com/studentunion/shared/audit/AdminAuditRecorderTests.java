package com.studentunion.shared.audit;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PublicMediaUsage;
import com.studentunion.shared.order.OrderItem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

@DisplayName("管理审计字段白名单")
class AdminAuditRecorderTests {
    private static final String PUBLIC_KEY = "content-cover/2026/07/5aed1f02-7f23-4350-89ee-d255533b0314.png";

    static Stream<Arguments> permitted() {
        return Stream.of(
                Arguments.of("title", "接待公告"), Arguments.of("displayCode", "A-12"),
                Arguments.of("removedMediaIds", List.of(UUID.randomUUID())), Arguments.of("quickFilter", false),
                Arguments.of("accountStatus", "SUSPENDED"), Arguments.of("roles", Set.of(ActorRole.REVIEWER)),
                Arguments.of("grantedCities", Set.of("cq")), Arguments.of("revokedSessionCount", 0),
                Arguments.of("provider", "TELEGRAM"), Arguments.of("adjustmentKind", "POINTS"),
                Arguments.of("direction", "DEBIT"), Arguments.of("amount", 1L),
                Arguments.of("ledgerEntryId", UUID.randomUUID()), Arguments.of("statDate", LocalDate.of(2026, 1, 1)),
                Arguments.of("statDate", "2024-02-29"), Arguments.of("settledCount", 0L),
                Arguments.of("tierLevel", 4), Arguments.of("auctionStatus", "CANCELLED"),
                Arguments.of("refundedCount", 0), Arguments.of("refundedPointsTotal", 0L),
                Arguments.of("winnerUserId", UUID.randomUUID()), Arguments.of("jobId", UUID.randomUUID()),
                Arguments.of("publicationId", UUID.randomUUID()), Arguments.of("purgedExpiredCount", 0),
                Arguments.of("format", "csv"), Arguments.of("format", "xlsx"),
                Arguments.of("exportedCount", 0), Arguments.of("purgedOrphanCount", 1L),
                Arguments.of("resubmittedCount", 100),
                Arguments.of("jobStatus", "PENDING"), Arguments.of("jobStatus", "PROCESSING"),
                Arguments.of("jobStatus", "SUCCEEDED"), Arguments.of("jobStatus", "FAILED"),
                Arguments.of("usage", PublicMediaUsage.LISTING_PUBLIC), Arguments.of("mediaType", "IMAGE"),
                Arguments.of("objectKey", PUBLIC_KEY), Arguments.of("thumbnailObjectKey", PUBLIC_KEY),
                Arguments.of("sizeBytes", 10L), Arguments.of("thumbnailSizeBytes", 10L));
    }

    @ParameterizedTest
    @MethodSource("permitted")
    @DisplayName("业务字段仅接受对应的结构化类型和值域")
    void accepts(String key, Object value) {
        assertThatCode(() -> AdminAuditRecorder.checkAttribute(key, value)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("审计集合序列化为有序的代码快照")
    void storesOnlyCodes() {
        assertThat(AdminAuditRecorder.checkAttribute("roles", Set.of(ActorRole.ADMIN, ActorRole.MEMBER)))
                .isEqualTo(List.of("ADMIN", "MEMBER"));
        assertThat(AdminAuditRecorder.checkAttribute("grantedCities", List.of("cq", new CityCode("cd"))))
                .isEqualTo(List.of("cd", "cq"));
    }

    @Test
    @DisplayName("长标题的审计快照按完整 Unicode 字符截取")
    void boundsSnapshotText() {
        String prefix = "😀".repeat(256);
        assertThat(AdminAuditRecorder.checkAttribute("title", prefix + "尾")).isEqualTo(prefix);
    }

    static Stream<Arguments> forbidden() {
        return Stream.of(Arguments.of("orders", List.of("原始请求")), Arguments.of("reorderedCount", -1),
                Arguments.of("format", "原始筛选词"), Arguments.of("format", 1),
                Arguments.of("exportedCount", -1), Arguments.of("exportedCount", "1"),
                Arguments.of("exportedCount", 1.5),
                Arguments.of("removedMediaIds", List.of(UUID.randomUUID(), "文件路径")),
                Arguments.of("quickFilter", "true"),
                Arguments.of("orders", List.of(new OrderItem(UUID.randomUUID(), -1, 0))),
                Arguments.of("orderedMediaIds", List.of("文件路径")), Arguments.of("title", 42),
                Arguments.of("password", "secret"), Arguments.of("token", "secret"),
                Arguments.of("roles", List.of(ActorRole.GUEST)), Arguments.of("roles", List.of("token")),
                Arguments.of("grantedCities", List.of("ab", "/private/key")), Arguments.of("provider", "OTHER"),
                Arguments.of("accountStatus", "missing"), Arguments.of("amount", 1), Arguments.of("amount", 0L),
                Arguments.of("statDate", "2026-02-30"), Arguments.of("ledgerEntryId", "secret"),
                Arguments.of("direction", "REFUND"), Arguments.of("adjustmentKind", "FROZEN"),
                Arguments.of("tierLevel", 0), Arguments.of("tierLevel", 5), Arguments.of("settledCount", -1),
                Arguments.of("refundedPointsTotal", -1L), Arguments.of("auctionStatus", "UNKNOWN"),
                Arguments.of("jobId", UUID.randomUUID().toString()), Arguments.of("publicationId", 42),
                Arguments.of("jobStatus", "READY"), Arguments.of("purgedExpiredCount", -1L),
                Arguments.of("purgedOrphanCount", -1), Arguments.of("resubmittedCount", 1.0),
                Arguments.of("serializedEvent", "{}"), Arguments.of("objectKey", "private"),
                Arguments.of("thumbnailObjectKey", "../" + PUBLIC_KEY), Arguments.of("usage", "other"),
                Arguments.of("mediaType", "PRIVATE_REVIEW_EVIDENCE"), Arguments.of("sizeBytes", 0L),
                Arguments.of("thumbnailSizeBytes", -1L));
    }

    @ParameterizedTest
    @MethodSource("forbidden")
    @DisplayName("未知字段及伪装为白名单字段的内容均被拒绝")
    void rejects(String key, Object value) {
        assertThatIllegalArgumentException().isThrownBy(() -> AdminAuditRecorder.checkAttribute(key, value));
    }
}
