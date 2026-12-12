package com.studentunion.identity.application.admin;

import java.time.Instant;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.authorization.method.AuthorizationAdvisorProxyFactory;
import org.springframework.security.core.context.SecurityContextHolder;

import com.studentunion.identity.api.IdentityOpsPort;
import com.studentunion.identity.api.IdentityStatsSnapshot;
import com.studentunion.identity.api.IdentityUserBrief;
import com.studentunion.identity.api.IdentityUserFilter;
import com.studentunion.identity.api.IdentityUserSnapshot;
import com.studentunion.identity.application.admin.view.AdminTelegramBinding;
import com.studentunion.identity.application.admin.view.AdminUserDetail;
import com.studentunion.identity.application.admin.view.AdminUserStats;
import com.studentunion.identity.application.admin.view.AdminUserSummary;
import com.studentunion.identity.domain.account.AccountStatus;
import com.studentunion.identity.infrastructure.admin.AdminIdentityReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.security.CurrentUserResolver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("账号运营端口")
class IdentityOpsAdapterTests {
    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant CREATED_AT = Instant.parse("2026-01-01T00:00:00Z");

    private final AdminIdentityReader reader = mock();
    private final IdentityGovernanceService governance = mock();
    private final CurrentUserResolver actors = new CurrentUserResolver(new AuthenticationTrustResolverImpl());
    private final IdentityOpsPort port = AuthorizationAdvisorProxyFactory.withDefaults()
            .proxy(new IdentityOpsAdapter(reader, governance, actors));
    private final CurrentUser admin = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));

    @BeforeEach
    void authenticateAdmin() {
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new TestingAuthenticationToken(admin.principalId(), null, ActorRole.ADMIN.authority()));
    }

    @AfterEach
    void clearActor() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("审核员不能借用传入的管理员身份执行治理")
    void rejectsReviewer() {
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken(UUID.randomUUID().toString(), null, ActorRole.REVIEWER.authority()));

        assertThatThrownBy(() -> port.suspend(USER_ID, 7, "账号复核", admin))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(governance);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("分项查询和组合查询均拒绝审核员读取账号")
    void protectsBothQueries(boolean useFilter) {
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken(UUID.randomUUID().toString(), null, ActorRole.REVIEWER.authority()));

        PageQuery page = PageQuery.of(0);
        var filter = new IdentityUserFilter(null, null, null);

        assertThatThrownBy(() -> {
            if (useFilter) {
                port.searchUsers(filter, page);
            } else {
                port.searchUsers(null, null, null, page);
            }
        }).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(reader);
    }

    @Nested
    @DisplayName("运营查询")
    class Queries {
        @Test
        @DisplayName("分别保留账号、绑定、角色、注册和邀请统计")
        void mapsStats() {
            when(reader.stats()).thenReturn(new AdminUserStats(100, 91, 9, 75, 8, 3, 12, 39, 16));

            assertThat(port.stats()).isEqualTo(new IdentityStatsSnapshot(100, 91, 9, 75, 8, 3, 12, 39, 16));
        }

        @Test
        @DisplayName("组合筛选透传原始关键词、角色与分页，返回账号摘要和跨页总数")
        void mapsFilteredPage() {
            PageQuery page = PageQuery.of(2, 10);
            EnumSet<ActorRole> roles = EnumSet.of(ActorRole.MEMBER, ActorRole.REVIEWER);
            var user = new AdminUserSummary(USER_ID, "qiu", "小秋", "INVITE", AccountStatus.SUSPENDED,
                    roles, true, 7, CREATED_AT);
            when(reader.users(" 小秋 ", AccountStatus.SUSPENDED, ActorRole.REVIEWER, null, null, page))
                    .thenReturn(new PageResult<>(List.of(user), page, 21));

            var filter = new IdentityUserFilter(" 小秋 ", " suspended ", ActorRole.REVIEWER);
            PageResult<IdentityUserBrief> result = port.searchUsers(filter, page);
            roles.clear();

            var brief = new IdentityUserBrief(USER_ID, "qiu", "小秋", "SUSPENDED",
                    Set.of(ActorRole.MEMBER, ActorRole.REVIEWER), true, 7);
            assertThat(result).isEqualTo(new PageResult<>(List.of(brief), page, 21));
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = "  ")
        @DisplayName("未指定筛选时按空条件查询，超出末页仍保留匹配总数")
        void preservesEmptyPage(@Nullable String status) {
            PageQuery page = PageQuery.of(1);
            when(reader.users(null, null, null, null, null, page)).thenReturn(new PageResult<>(List.of(), page, 8));

            PageResult<IdentityUserBrief> result = port.searchUsers(null, status, null, page);

            assertThat(result).isEqualTo(new PageResult<IdentityUserBrief>(List.of(), page, 8));
        }

        @Test
        @DisplayName("未知状态在读库前拒绝，避免扩大查询范围")
        void rejectsInvalidStatus() {
            assertThatThrownBy(() -> port.searchUsers(null, "unknown", null, PageQuery.of(0)))
                    .isInstanceOfSatisfying(BusinessException.class,
                            error -> assertThat(error.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
            verifyNoInteractions(reader);
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("详情保留角色、动态分城、绑定摘要和三项计数，未绑定时核验时间为空")
        void mapsDetail(boolean bound) {
            Instant verifiedAt = bound ? CREATED_AT.plusSeconds(60) : null;
            AdminTelegramBinding telegram = bound
                    ? new AdminTelegramBinding(true, "12345", "external", "外部昵称", verifiedAt)
                    : new AdminTelegramBinding(false, null, null, null, null);
            EnumSet<ActorRole> roles = EnumSet.of(ActorRole.REVIEWER);
            var cities = new HashSet<>(Set.of("cd", "cq"));
            when(reader.detail(USER_ID)).thenReturn(new AdminUserDetail(
                    USER_ID, "qiu", "小秋", null, "INVITE",
                    AccountStatus.ACTIVE, roles, cities, telegram,
                    2, 5, 13, 7, CREATED_AT, CREATED_AT.plusSeconds(120)));

            IdentityUserSnapshot result = port.userDetail(USER_ID);
            roles.clear();
            cities.clear();

            assertThat(result).isEqualTo(new IdentityUserSnapshot(
                    USER_ID, "qiu", "小秋", "ACTIVE", Set.of(ActorRole.REVIEWER), Set.of("cd", "cq"),
                    bound, verifiedAt, 2, 5, 13, 7));
        }
    }

    @Nested
    @DisplayName("治理委派")
    class Governance {
        @Test
        @DisplayName("传入其他管理员的身份不能绕过本人治理限制")
        void rejectsMismatchedActor() {
            var other = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));
            UUID self = UUID.fromString(admin.principalId());

            assertThatThrownBy(() -> port.suspend(self, 7, "复核", other)).isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(governance);
        }

        static Stream<String> invalidReasons() {
            return Stream.of("", "   ", "长".repeat(501));
        }

        @ParameterizedTest
        @MethodSource("invalidReasons")
        @DisplayName("空白或超过 500 字的审计原因在写入前拒绝")
        void rejectsInvalidReason(String reason) {
            assertThatThrownBy(() -> port.revokeSessions(USER_ID, reason, admin))
                    .isInstanceOfSatisfying(BusinessException.class,
                            error -> assertThat(error.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
            verifyNoInteractions(governance);
        }

        @Test
        @DisplayName("停用按原版本、原因和操作者提交，返回实际保存版本")
        void suspends() {
            when(governance.suspend(USER_ID, 7, "异常登录", admin)).thenReturn(12L);

            assertThat(port.suspend(USER_ID, 7, "异常登录", admin)).isEqualTo(12L);
        }

        @Test
        @DisplayName("恢复按原版本、原因和操作者提交，返回实际保存版本")
        void activates() {
            when(governance.activate(USER_ID, 12, "复核通过", admin)).thenReturn(15L);

            assertThat(port.activate(USER_ID, 12, "复核通过", admin)).isEqualTo(15L);
        }

        @Test
        @DisplayName("按目标账号和审计信息吊销会话，返回实际吊销数")
        void revokesSessions() {
            when(governance.revokeSessions(USER_ID, "设备遗失", admin)).thenReturn(3);

            assertThat(port.revokeSessions(USER_ID, "设备遗失", admin)).isEqualTo(3);
        }

        @Test
        @DisplayName("解绑原样传递目标、已读版本、原因和操作者")
        void unbindsTelegram() {
            port.unbindTelegram(USER_ID, 9, "绑定复核", admin);

            verify(governance).unbindTelegram(USER_ID, 9, "绑定复核", admin);
        }

        @Test
        @DisplayName("治理版本冲突原样返回，不读取新版本重试")
        void propagatesConflict() {
            var conflict = new ConflictException("资料版本已变更");
            when(governance.suspend(USER_ID, 7, "异常登录", admin)).thenThrow(conflict);

            assertThatThrownBy(() -> port.suspend(USER_ID, 7, "异常登录", admin)).isSameAs(conflict);
            verifyNoInteractions(reader);
        }
    }
}
