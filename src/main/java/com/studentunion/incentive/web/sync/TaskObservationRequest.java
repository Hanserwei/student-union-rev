package com.studentunion.incentive.web.sync;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import tools.jackson.databind.annotation.JsonDeserialize;

import com.studentunion.shared.web.json.ExactIntegerConverter;

/**
 * 累计完成量，乱序收到的较小值不会倒扣进度。
 *
 * @param observed 同步方观测到的非负累计完成量，乱序到达的较小观测值不会减少进度
 */
record TaskObservationRequest(@NotNull @PositiveOrZero @JsonDeserialize(converter = ExactIntegerConverter.class) Integer observed) {}
