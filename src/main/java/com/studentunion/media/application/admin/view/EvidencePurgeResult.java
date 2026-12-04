package com.studentunion.media.application.admin.view;

/** 每类各自的已提交销毁数，以及批次结束时仍符合条件的资产是否存在。 */
public record EvidencePurgeResult(int purgedExpiredCount, int purgedOrphanCount,
        boolean hasMoreExpired, boolean hasMoreOrphans) {}
