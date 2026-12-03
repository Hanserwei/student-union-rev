package com.studentunion.incentive.web.sync;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** 累计完成量，乱序收到的较小值不会倒扣进度。 */
record TaskObservationRequest(@NotNull @PositiveOrZero Integer observed) {}
