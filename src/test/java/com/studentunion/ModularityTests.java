package com.studentunion;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Spring Modulith 架构守卫")
class ModularityTests {

    @Test
    @DisplayName("发现全部十个模块、验证模块依赖并生成架构文档")
    void verifiesAllDeclaredModuleBoundaries() {
        ApplicationModules modules = ApplicationModules.of(StudentUnionApplication.class);

        assertThat(modules.stream().map(module -> module.getIdentifier().toString()))
                .containsExactlyInAnyOrder("shared", "region", "catalog", "content", "media", "identity",
                        "report", "incentive", "auction", "telegrambot");
        // 同名的测试根包声明会遮蔽生产注解。模块仍能被发现，但其依赖白名单会失效。
        ApplicationModule bot = modules.getModuleByName("telegrambot").orElseThrow();
        assertThat(bot.getDisplayName()).isEqualTo("Telegram Bot");
        assertThat(bot.getAllowedDependencies(modules)).extracting(Object::toString)
                .containsExactlyInAnyOrder("shared",
                        "region", "region :: api",
                        "catalog", "catalog :: api",
                        "content", "content :: api",
                        "media", "media :: api",
                        "identity", "identity :: api",
                        "report", "report :: api",
                        "incentive", "incentive :: api",
                        "auction", "auction :: api");

        modules.verify();
        new Documenter(modules).writeDocumentation();
    }

    @ParameterizedTest
    @ValueSource(strings = {"shared", "telegrambot"})
    @DisplayName("共享基础设施与 Bot 各自按实际包名分片，禁止子包之间形成依赖环")
    void verifiesInternalPackages(String module) {
        String root = "com.studentunion." + module;
        var importer = new ClassFileImporter().withImportOption(new ImportOption.DoNotIncludeTests());
        slices().matching(root + ".(**)").should().beFreeOfCycles()
                .check(importer.importPackages(root));
    }
}
