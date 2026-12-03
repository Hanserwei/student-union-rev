package com.studentunion.incentive.web.sync;

import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.incentive.application.IncentiveSyncService;

/** 复用管理路由授权和写请求 CSRF 校验，避免普通会员自行上报积分依据。 */
@RestController
@RequestMapping("/api/v1/admin/incentives")
class IncentiveSyncController {
    private final IncentiveSyncService sync;

    IncentiveSyncController(IncentiveSyncService sync) {
        this.sync = sync;
    }

    @PutMapping("/speech-samples")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void speech(@Valid @RequestBody SpeechSampleRequest sample) {
        sync.speech(sample.telegramUserId(), sample.statDate(), sample.messageCount(), sample.sampledAt());
    }

    @PutMapping("/tasks/{taskId}/members/{userId}/progress")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void task(@PathVariable UUID taskId, @PathVariable UUID userId, @Valid @RequestBody TaskObservationRequest sample) {
        sync.task(userId, taskId, sample.observed());
    }
}
