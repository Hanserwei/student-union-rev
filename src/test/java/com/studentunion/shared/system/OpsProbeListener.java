package com.studentunion.shared.system;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.boot.test.context.TestComponent;
import org.springframework.modulith.events.ApplicationModuleListener;

/** 指定事件可暂时拒收，修复后由同一监听器实际处理框架发起的重投。 */
@TestComponent
class OpsProbeListener {
    static final String ID = "test.ops-recovery";
    private final Set<UUID> unavailable = ConcurrentHashMap.newKeySet();
    private final Set<UUID> delivered = ConcurrentHashMap.newKeySet();

    void reject(UUID id) { unavailable.add(id); }
    void repair(UUID id) { unavailable.remove(id); }
    boolean delivered(UUID id) { return delivered.contains(id); }

    /** 失败模拟外部依赖中断，标记仅在本次消费成功时留下。 */
    @ApplicationModuleListener(id = ID)
    public void accept(OpsProbeEvent event) {
        if (unavailable.contains(event.id())) {
            throw new IllegalStateException("测试监听器暂时不可用");
        }
        delivered.add(event.id());
    }
}
