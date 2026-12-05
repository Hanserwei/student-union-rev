package com.studentunion.shared.system;

import java.util.UUID;

/**
 * 独立于业务模块的测试载荷，私有标记用于检测元数据投影是否越界。
 *
 * @param id 运维重投测试中识别同一业务载荷的唯一标识
 * @param privateMarker 仅供测试监听器读取的私有标记，用于断言运维响应不包含事件载荷
 */
record OpsProbeEvent(UUID id, String privateMarker) {}
