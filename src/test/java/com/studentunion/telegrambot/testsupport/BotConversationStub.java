package com.studentunion.telegrambot.testsupport;

import java.util.Optional;

import org.jspecify.annotations.Nullable;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.telegrambot.state.BotCommitActions;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotConversationRepository;

/** 单个私聊的步骤替身。按双重身份区分操作员，角色变化不影响步骤归属。过期和并发由持久化测试验证。 */
public final class BotConversationStub implements BotConversationRepository {
    private @Nullable TelegramOperator owner;
    private @Nullable BotConversation active;

    /** {@inheritDoc} */
    @Override
    public void save(TelegramOperator operator, BotConversation conversation) {
        owner = operator;
        active = conversation;
        BotCommitActions.onFailure(() -> {
            if (active == conversation) {
                clear(operator);
            }
        });
    }

    /** {@inheritDoc} */
    @Override
    public Optional<BotConversation> findActive(TelegramOperator operator) {
        return owns(operator) ? Optional.ofNullable(active) : Optional.empty();
    }

    /** {@inheritDoc} */
    @Override
    public void clear(TelegramOperator operator) {
        if (owns(operator)) {
            active = null;
            owner = null;
        }
    }

    private boolean owns(TelegramOperator operator) {
        return owner != null && owner.telegramUserId() == operator.telegramUserId()
                && owner.userId().equals(operator.userId());
    }
}
