package com.studentunion;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("开发种子迁移的位置隔离")
class SeedProfileTests {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "dev,seed | true", "dev | false", "dev,test | false",
            "dev,seed,test | false", "dev,seed,prod | false"
    })
    @DisplayName("仅显式选择种子的本地配置可加载演示记录")
    void isolatesSeedLocations(String profiles, boolean includesSeed) {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.profiles.active=" + profiles)
                .run(context -> {
                    List<String> locations = Binder.get(context.getEnvironment())
                            .bind("spring.flyway.locations", Bindable.listOf(String.class))
                            .orElse(List.of("classpath:db/migration"));

                    assertThat(locations.contains("classpath:db/seed")).isEqualTo(includesSeed);
                    assertThat(locations).contains("classpath:db/migration");
                });
    }
}
