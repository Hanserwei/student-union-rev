package com.studentunion.shared.system;

import java.util.UUID;

/** 独立于业务模块的测试载荷，私有标记用于检测元数据投影是否越界。 */
record OpsProbeEvent(UUID id, String privateMarker) {}
