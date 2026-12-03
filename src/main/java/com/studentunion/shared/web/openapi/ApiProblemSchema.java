package com.studentunion.shared.web.openapi;

import java.util.Arrays;
import java.util.List;

import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;

import com.studentunion.shared.error.ErrorCode;

/** 与过滤链和 MVC 共用的 ProblemDetail 线协议保持一致，前端只需处理一种错误结构。 */
final class ApiProblemSchema {
    static final String NAME = "ApiProblem";

    private ApiProblemSchema() {}

    static Schema<?> create() {
        var violation = new ObjectSchema();
        violation.addProperty("field", new StringSchema()).addProperty("message", new StringSchema());
        violation.setRequired(List.of("field", "message"));

        var problem = new ObjectSchema();
        problem.addProperty("type", new StringSchema().format("uri"));
        problem.addProperty("title", new StringSchema());
        problem.addProperty("status", new IntegerSchema());
        problem.addProperty("detail", new StringSchema());
        problem.addProperty("instance", new StringSchema().format("uri"));
        var code = new StringSchema();
        code.setEnum(Arrays.stream(ErrorCode.values()).map(Enum::name).toList());
        problem.addProperty("code", code);
        problem.addProperty("timestamp", new StringSchema().format("date-time"));
        problem.addProperty("traceId", new StringSchema().format("uuid"));
        problem.addProperty("fieldErrors", new ArraySchema().items(violation));
        problem.setRequired(List.of("status", "code", "timestamp", "traceId", "fieldErrors"));
        return problem;
    }
}
