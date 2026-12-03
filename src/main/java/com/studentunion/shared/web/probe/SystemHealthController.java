package com.studentunion.shared.web.probe;

import java.time.Clock;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.web.city.CityContextHolder;

@RestController
class SystemHealthController {

    private final String serviceName;
    private final Clock clock;

    SystemHealthController(@Value("${spring.application.name}") String serviceName, Clock clock) {
        this.serviceName = serviceName;
        this.clock = clock;
    }

    @GetMapping("/api/v1/public/ping")
    PingResponse ping() {
        CityCode city = CityContextHolder.requireCurrentCity();
        return new PingResponse(serviceName, city.value(), clock.instant());
    }
}
