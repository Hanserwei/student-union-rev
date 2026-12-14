package com.studentunion.telegrambot.testsupport;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackRepository;
import com.studentunion.telegrambot.state.BotNavigation;

/** 单线程私聊测试的令牌仓储。按双重身份核对持有人，导航可重读，写入仅可消费一次。 */
public final class BotCallbackStub implements BotCallbackRepository {
    private final Map<String, Issued> issued = new HashMap<>();
    private long sequence;

    /** 为当前操作者生成本次测试内不复用的回调标识。 */
    @Override
    public String issue(TelegramOperator operator, BotCallbackAction action) {
        String key = Long.toString(++sequence);
        issued.put(key, new Issued(operator, action));
        return PREFIX + key;
    }

    /** 归属错误时保留原令牌，只有持有人的写入按钮才在首次认领时移除。 */
    @Override
    public Optional<BotCallbackAction> consume(TelegramOperator operator, String tokenId) {
        Issued item = issued.get(tokenId);
        if (item == null || !item.owner().userId().equals(operator.userId())
                || item.owner().telegramUserId() != operator.telegramUserId()) {
            return Optional.empty();
        }
        if (!BotNavigation.reusable(item.action())) {
            issued.remove(tokenId);
        }
        return Optional.of(item.action());
    }

    /** 核对按钮内容时不模拟点击，保留原令牌的可用性。 */
    public BotCallbackAction peek(String token) {
        return Objects.requireNonNull(issued.get(token.substring(PREFIX.length())), "无有效令牌").action();
    }

    /** 让已签发的按钮全部过期，后续序号不能复用。 */
    public void expireAll() {
        issued.clear();
    }

    /**
     * @param owner 签发时的绑定双方，角色变化不改变归属
     * @param action 存放在服务端的回调快照
     */
    private record Issued(TelegramOperator owner, BotCallbackAction action) {}
}
