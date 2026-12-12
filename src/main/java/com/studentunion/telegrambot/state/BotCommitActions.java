package com.studentunion.telegrambot.state;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

/**
 * 一个私聊更新的外发缓冲。ScopedValue 只覆盖当前同步调用，回滚时整批丢弃，
 * 提交后由原线程依序发送，避免在网络等待期间占用数据库连接。
 */
public final class BotCommitActions {
    private static final ScopedValue<BotCommitActions> CURRENT = ScopedValue.newInstance();
    private final List<Runnable> deliveries = new ArrayList<>();
    private final List<Runnable> compensations = new ArrayList<>();
    private @Nullable DirectWriteReceipt receipt;
    private @Nullable UUID observedStep;
    private @Nullable UUID removedStep;
    private @Nullable Runnable conflictReply;
    private @Nullable Runnable batch;
    private @Nullable Runnable progress;

    /** 让本次处理器调用产生的外发动作绑定到当前缓冲。 */
    public @Nullable String capture(Supplier<@Nullable String> action) {
        return ScopedValue.where(CURRENT, this).call(action::get);
    }

    /** 当前更新实际读到的步骤才允许被推进或清除。 */
    public static void observe(UUID step) {
        if (CURRENT.isBound()) {
            CURRENT.get().observedStep = step;
        }
    }

    /** 首次开始或取消任意当前步骤时没有被读取的版本。 */
    public static @Nullable UUID expectedStep() {
        return CURRENT.isBound() ? CURRENT.get().observedStep : null;
    }

    /** 业务拒绝导致外层回滚时仍应结束已确认的原步骤，不能清空新对话。 */
    public static void removed(UUID step) {
        if (CURRENT.isBound()) {
            CURRENT.get().removedStep = step;
            CURRENT.get().observedStep = null;
        }
    }

    /** 发生终态拒绝时需要清除的原步骤，没有主动退出对话时为空。 */
    public @Nullable UUID removedStep() {
        return removedStep;
    }

    /** 没有外层事务的独立调用可直接发送。 */
    public static void deliver(Runnable action) {
        if (CURRENT.isBound()) {
            CURRENT.get().deliveries.add(action);
        } else {
            action.run();
        }
    }

    /** 提示未能送达时只撤销与本次提示匹配的输入步骤。 */
    public static void onFailure(Runnable action) {
        if (CURRENT.isBound()) {
            CURRENT.get().compensations.add(action);
        }
    }

    /** 保存重新签发只读导航的动作。原事务回滚后，普通回复队列里的令牌也已失效。 */
    public static void onConflict(Runnable reply) {
        if (CURRENT.isBound()) {
            CURRENT.get().conflictReply = reply;
        }
    }

    /** 仅在拒绝收据已提交后重建冲突卡，不重放原调用或其他排队消息。 */
    public boolean replyToConflict() {
        if (conflictReply == null) {
            return false;
        }
        conflictReply.run();
        return true;
    }

    /** 有独立物理提交的运维操作在认领提交后执行，不重放部分完成的批次。 */
    public static void independent(Runnable action) {
        if (CURRENT.isBound()) {
            CURRENT.get().batch = action;
        } else {
            action.run();
        }
    }

    /** 每次独立提交后更新已受理批次数，方便中断时对账。 */
    public static void checkpoint() {
        if (CURRENT.isBound() && CURRENT.get().progress != null) {
            CURRENT.get().progress.run();
        }
    }

    /** 是否需要先将收据登记为执行中。 */
    public boolean hasBatch() {
        return batch != null;
    }

    /** 执行独立操作，网络回复继续留到操作完成之后。 */
    public void runBatch(Runnable checkpoint) {
        progress = checkpoint;
        if (batch != null) {
            ScopedValue.where(CURRENT, this).run(batch);
        }
    }

    /** 仅在数据库事务成功提交后调用，发送失败不回滚已提交的业务。 */
    public void send() {
        try {
            deliveries.forEach(Runnable::run);
        } catch (RuntimeException failure) {
            compensations.forEach(Runnable::run);
            throw failure;
        }
    }

    /** 仅记录稳定的写入目标和版本，不保存命令正文、自由文本或回调参数。 */
    public static void recordWrite(UUID target, long version) {
        if (CURRENT.isBound()) {
            CURRENT.get().receipt = new DirectWriteReceipt(target, version);
        }
    }

    /** 仅显式声明直写结果的指令需要检测消息先后顺序。 */
    public @Nullable DirectWriteReceipt receipt() {
        return receipt;
    }
}
