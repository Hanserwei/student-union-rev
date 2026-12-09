package com.studentunion.shared.web.openapi;

import java.math.BigDecimal;
import java.util.Iterator;
import java.util.Set;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;

/** 补齐 MVC 与 OpenAPI 对运营表单字段位置以及按 HTTP 方法变化的版本要求的表达差异。 */
final class AdminWriteDocumentation {
    static final String PUBLIC_UPLOAD = "/api/v1/admin/media/public";
    private static final Set<String> UPLOADS = Set.of("/api/v1/admin/listings/{listingId}/real-shots", PUBLIC_UPLOAD);
    private static final Set<String> INCENTIVE_REVISIONS = Set.of(
            "/api/v1/admin/incentives/activities/{id}", "/api/v1/admin/incentives/tasks/{id}");
    private static final Set<String> MULTIPART_FIELDS = Set.of("mediaType", "sortOrder", "expectedVersion", "cityCode", "usage");

    private AdminWriteDocumentation() {
    }

    static void apply(OpenAPI api) {
        Schema<?> tagStatus = api.getComponents().getSchemas().get("TagBatchStatusRequest");
        if (tagStatus != null) {
            // 必须有至少一个实际的布尔值，同时提供两项也合法。
            for (String flag : new String[]{"enabled", "quickFilter"}) {
                tagStatus.addAnyOfItem(new ObjectSchema().addProperty(flag, new BooleanSchema()).addRequiredItem(flag));
            }
        }
        api.getPaths().forEach((path, item) -> {
            if (UPLOADS.contains(path) && item.getPost() != null) {
                describeFormFields(item.getPost());
            }
            if (item.getPut() != null && (path.startsWith("/api/v1/admin/content/") || INCENTIVE_REVISIONS.contains(path))) {
                requireExpectedVersion(item.getPut());
            }
        });
    }

    /** Servlet 将 multipart 文本控件暴露为请求参数，客户端生成器需将它们写进表单正文。 */
    private static void describeFormFields(Operation upload) {
        Schema<?> form = upload.getRequestBody().getContent().get("multipart/form-data").getSchema();
        for (Iterator<Parameter> fields = upload.getParameters().iterator(); fields.hasNext();) {
            Parameter field = fields.next();
            if ("query".equals(field.getIn()) && MULTIPART_FIELDS.contains(field.getName())) {
                form.addProperty(field.getName(), field.getSchema());
                if (Boolean.TRUE.equals(field.getRequired())) {
                    form.addRequiredItem(field.getName());
                }
                fields.remove();
            }
        }
        // Springdoc 3.2.1 直接按 @RequestPart.required() 收集必填项，MVC 还会识别缩略图的 @Nullable。
        form.getRequired().remove("thumbnail");
    }

    /** CMS 和激励运营创建与整包修订复用内容字段，只有修订的请求体必须提供非空已读版本。 */
    private static void requireExpectedVersion(Operation update) {
        MediaType json = update.getRequestBody().getContent().get("application/json");
        var version = new ObjectSchema();
        version.addProperty("expectedVersion", new IntegerSchema().format("int64").minimum(BigDecimal.ZERO));
        version.addRequiredItem("expectedVersion");
        json.setSchema(new Schema<>().addAllOfItem(json.getSchema()).addAllOfItem(version));
    }
}
