package com.studentunion.shared.system.resubmission;

import java.util.UUID;

/** 选中时观察到的状态与投递次数，用于认领时发现期间发生的处理或重投。 */
record PublicationCandidate(UUID id, String status, int attempts, boolean completed) {}
