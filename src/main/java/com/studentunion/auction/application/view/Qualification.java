package com.studentunion.auction.application.view;

import java.time.Instant;

/** 中标时复制的资格名称、代码及授予时刻。 */
public record Qualification(String qualificationCode, String qualificationName, Instant grantedAt) {}
