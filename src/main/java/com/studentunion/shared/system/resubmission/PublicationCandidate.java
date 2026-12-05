package com.studentunion.shared.system.resubmission;

import java.util.UUID;

/**
 * 选中时观察到的状态与投递次数，用于认领时发现期间发生的处理或重投。
 *
 * @param id 本次尝试认领的发布记录 UUID
 * @param status 选取候选时读取的投递状态，认领时须与当前状态一致
 * @param attempts 选取时已登记的尝试次数，用于发现状态相同但代次已变化的记录
 * @param completed 选取候选时该发布是否已有完成时间
 */
record PublicationCandidate(
        UUID id,
        String status,
        int attempts,
        boolean completed) {}
