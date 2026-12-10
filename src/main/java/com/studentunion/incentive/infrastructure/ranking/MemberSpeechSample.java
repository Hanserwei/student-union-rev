package com.studentunion.incentive.infrastructure.ranking;

import java.util.UUID;

import com.studentunion.incentive.domain.SpeechObservation;

/**
 * 已核验参榜资格、可直接进入短事务批写的快照。
 * @param user 当前有效绑定对应的站内标识
 * @param observation 通过时间和计数校验的 UTC 日累计读数
 */
public record MemberSpeechSample(UUID user, SpeechObservation observation) {}
