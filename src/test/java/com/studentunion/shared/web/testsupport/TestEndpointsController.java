package com.studentunion.shared.web.testsupport;

import java.sql.SQLException;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.web.city.CityContextHolder;

/**
 * 共享 Web 基础设施的测试桩端点，使鉴权、验证和异常映射可以独立于未来业务 Controller 测试。
 */
@RestController
@TestComponent
public class TestEndpointsController {

    /** 供测试观察当前请求实际绑定的城市。 */
    public static final String CITY = "/api/v1/public/test/city";
    /** 供测试执行 Bean Validation 以及受 CSRF 保护的写请求。 */
    public static final String VALIDATION = "/api/v1/public/test/validation";

    private final Validator validator;

    TestEndpointsController(Validator validator) {
        this.validator = validator;
    }

    @GetMapping(CITY)
    String city() {
        return CityContextHolder.requireCurrentCity().value();
    }

    @GetMapping({"/api/v1/test", "/api/v1/admin/test", "/api/v1/review/test"})
    String protectedRoute() {
        return "ok";
    }

    /**
     * 通过公开 URL 验证方法级授权仍要求管理角色。
     *
     * @return 通过授权后的测试响应
     */
    @PreAuthorize("hasRole(T(com.studentunion.shared.domain.ActorRole).ADMIN.roleName())")
    @GetMapping("/api/v1/public/test/method-security")
    public String methodSecurity() {
        return "ok";
    }

    @PostMapping(VALIDATION)
    void validate(@Valid @RequestBody TestValidationPayload payload) {
    }

    @GetMapping("/api/v1/public/test/constraint")
    void validateConstraint() {
        throw new ConstraintViolationException(validator.validate(new TestValidationPayload("")));
    }

    @GetMapping("/api/v1/public/test/method-parameter")
    String validateParameter(@RequestParam("value") @NotBlank String value) {
        return value;
    }

    @GetMapping("/api/v1/public/test/method-return")
    @NotBlank
    String invalidReturnValue() {
        return "";
    }

    @GetMapping("/api/v1/public/test/failure/{failure}")
    void fail(@PathVariable("failure") String failure) {
        throw switch (failure) {
            case "business" -> new BusinessException("The request violates a business rule.");
            case "specific-business" -> new BusinessException(ErrorCode.VALIDATION_FAILED, "Invalid business input.");
            case "missing" -> new ResourceNotFoundException("The resource was not found.");
            case "forbidden" -> new ForbiddenException("Access was denied.");
            case "conflict" -> new ConflictException("The resource state has changed.");
            case "lock-conflict" -> new CannotAcquireLockException("数据库锁详情");
            case "40P01", "40001" -> new UncategorizedSQLException("数据库锁详情", "DELETE", new SQLException("内部详情", failure));
            case "authentication" -> new BadCredentialsException("private exception details");
            default -> new IllegalStateException("private exception details");
        };
    }
}
