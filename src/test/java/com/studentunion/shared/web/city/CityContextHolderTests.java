package com.studentunion.shared.web.city;

import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.studentunion.shared.domain.CityCode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("城市上下文持有器")
class CityContextHolderTests {

    @AfterEach
    void clearCity() {
        CityContextHolder.clear();
    }

    @Test
    @DisplayName("缺少请求上下文时提供明确的诊断信息")
    void requiresBoundCity() {
        assertThatThrownBy(CityContextHolder::requireCurrentCity)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No city context");
    }

    @Test
    @DisplayName("异步虚拟线程不会隐式继承请求城市")
    void doesNotInheritIntoAsyncThreads() throws Exception {
        CityCode city = new CityCode("cq");
        CityContextHolder.set(city);

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Optional<CityCode>> childCity = executor.submit(CityContextHolder::currentCity);

            assertThat(childCity.get()).isEmpty();
        }
        assertThat(CityContextHolder.requireCurrentCity()).isEqualTo(city);
    }
}
