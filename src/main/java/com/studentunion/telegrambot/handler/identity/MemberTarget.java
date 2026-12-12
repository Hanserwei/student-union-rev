package com.studentunion.telegrambot.handler.identity;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.identity.api.IdentityOpsPort;
import com.studentunion.identity.api.IdentityUserBrief;
import com.studentunion.identity.api.IdentityUserFilter;
import com.studentunion.identity.api.IdentityUserSnapshot;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;

/**
 * 会员操作的明确目标，展示登录名便于人工核对，写入只使用站内标识。
 * @param userId 目标会员的站内 UUID
 * @param username 定位时的完整站内用户名
 */
public record MemberTarget(UUID userId, String username) {
    private static final Pattern UUID_FORMAT = Pattern.compile(
            "(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    /** @throws ConflictException 缺失站内标识或展示名，无法安全确认目标 */
    public MemberTarget {
        if (userId == null || username == null || username.isBlank()) {
            throw new ConflictException("缺少完整的会员信息");
        }
    }

    /** 只解析完整 UUID，避免将含连字符的合法用户名当成 JDK 也能解析的短 UUID。 */
    public static Optional<UUID> parseId(String input) {
        return UUID_FORMAT.matcher(input).matches() ? Optional.of(UUID.fromString(input)) : Optional.empty();
    }

    /**
     * 核账和调账必须命中明确的站内账号。搜索还会匹配昵称、邀请码和外部标识，不能按结果顺序猜测。
     * @return 包含停用会员在内的精确匹配目标
     * @throws BusinessException 无完整用户名匹配或匹配范围过大
     * @throws com.studentunion.shared.error.ResourceNotFoundException 指定 UUID 对应的账号不存在
     */
    public static MemberTarget resolve(IdentityOpsPort identity, String input) {
        Optional<UUID> id = parseId(input);
        if (id.isPresent()) {
            IdentityUserSnapshot user = identity.userDetail(id.orElseThrow());
            return new MemberTarget(user.userId(), user.username());
        }
        if (!input.matches("[\\p{L}\\p{N}_.-]{3,32}")) {
            throw new BusinessException("请填写完整的站内用户名或会员 UUID。");
        }

        var filter = new IdentityUserFilter(input, null, null);
        // 端口按注册时间倒序返回，较早注册的完整用户名可能排在子串匹配项之后。
        for (int page = 0; (long) page * PageQuery.MAX_SIZE <= PageQuery.MAX_OFFSET; page++) {
            PageResult<IdentityUserBrief> matches = identity.searchUsers(filter,
                    PageQuery.of(page, PageQuery.MAX_SIZE));
            for (IdentityUserBrief user : matches.items()) {
                if (user.username().equalsIgnoreCase(input)) {
                    return new MemberTarget(user.userId(), user.username());
                }
            }
            if (!matches.hasNext()) {
                throw new BusinessException("未找到完整匹配的站内用户名，请用 /user 核对。");
            }
        }
        throw new BusinessException("候选过多，请使用会员 UUID。");
    }

    /** 从对话或确认按钮的站内快照恢复会员，不再按名称重新检索。 */
    public static MemberTarget from(JsonNode data) {
        UUID id = parseId(data.path("userId").stringValue(""))
                .orElseThrow(() -> new ConflictException("缺少有效的会员标识"));
        return new MemberTarget(id, data.path("username").stringValue(""));
    }

    /** 每次独立构造快照，避免为确认卡片追加理由时修改已有对话。 */
    public ObjectNode payload() {
        return JsonNodeFactory.instance.objectNode().put("userId", userId.toString()).put("username", username);
    }

    /** 返回供管理员核对账号归属的单行文本，不包含外部身份标识。 */
    public String label() {
        return username + "（" + userId + "）";
    }
}
