package com.studentunion.shared.web.openapi;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem.HttpMethod;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.http.HttpStatus;

import com.studentunion.shared.export.AdminExportResponses;
import com.studentunion.shared.export.ExportFormat;

/** 公开读、登录读、带 CSRF 的写操作各有独立的客户端认证要求。 */
final class BrowserApiDocumentation {
    private static final String SESSION = "MemberSession";
    private static final String CSRF = "SpaCsrf";
    private static final Set<String> PROFILE_WRITES = Set.of(
            "/api/v1/me/display-name", "/api/v1/me/avatar", "/api/v1/me/avatar/telegram");
    private static final Set<HttpMethod> WRITES = Set.of(HttpMethod.POST, HttpMethod.PUT, HttpMethod.PATCH,
            HttpMethod.DELETE);

    private BrowserApiDocumentation() {}

    static void apply(OpenAPI api, String cookieName) {
        // 同源部署时，导出的快照也能在另一个环境使用，不固化联调端口。
        api.setInfo(new Info().title("Student Union 浏览、运营与审核接口").version("1.0")
                .description("管理端 /api/v1/admin/** 要求 ADMIN 会话，按显式参数选择城市。"
                        + "审核端 /api/v1/review/** 要求 REVIEWER 或 ADMIN 并校验站点授权。"
                        + "浏览器写请求同时提交 XSRF-TOKEN Cookie 和 X-XSRF-TOKEN 请求头。"));
        api.setServers(List.of(new Server().url("/")));
        Components components = api.getComponents();
        components.addSchemas(ApiProblemSchema.NAME, ApiProblemSchema.create());
        components.addSecuritySchemes(SESSION, new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                .in(SecurityScheme.In.COOKIE).name(cookieName).description("登录时签发的 HttpOnly 会话 Cookie"));
        components.addSecuritySchemes(CSRF, new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                .in(SecurityScheme.In.HEADER).name("X-XSRF-TOKEN")
                .description("同源取自 XSRF-TOKEN Cookie；获准跨域的前端从 GET /api/v1/public/ping 响应头读取。认证成功及退出后重新获取。"));
        api.getPaths().forEach((path, item) -> {
            if (path.startsWith("/api/v1/")) {
                item.readOperationsMap().forEach((method, operation) -> document(path, method, operation));
            }
        });
    }

    private static void document(String path, HttpMethod method, Operation operation) {
        operation.getResponses().forEach((status, response) -> {
            Content content = response.getContent();
            if (status.startsWith("2") && content != null && content.containsKey("*/*")) {
                // 没有显式 produces 的 C 端 DTO 通过 MVC 的 JSON 转换器输出。
                content.put("application/json", content.remove("*/*"));
            }
        });
        documentTransfers(path, method, operation);
        if (method == HttpMethod.GET) {
            documentBrowserReads(path, operation);
        }
        boolean write = WRITES.contains(method);
        documentAccess(path, write, operation);
        if (!documentBatchResult(operation)) {
            documentResourceErrors(path, method, operation);
            documentUploads(path, method, operation);
        }
    }

    /** 导出、模板与异步任务沿用各自的附件和容量边界，取消任务不接收新文件。 */
    private static void documentTransfers(String path, HttpMethod method, Operation operation) {
        if (method == HttpMethod.GET && path.startsWith("/api/v1/admin/") && path.endsWith("/export")) {
            documentExportDownload(operation);
        }
        if (path.equals("/api/v1/admin/data-transfer/templates/{dataset}")) {
            operation.getResponses().get("200")
                    .addHeaderObject("Content-Disposition", new Header().schema(new StringSchema()))
                    .addHeaderObject("Cache-Control", new Header().schema(new StringSchema().example("no-store")))
                    .addHeaderObject("X-Content-Type-Options",
                            new Header().schema(new StringSchema().example("nosniff")));
        }
        if (path.startsWith("/api/v1/admin/data-transfer/jobs/")) {
            if (method == HttpMethod.GET && (path.endsWith("/result") || path.endsWith("/errors"))) {
                documentTransferDownload(operation, path.endsWith("/result"));
            } else if (method == HttpMethod.POST && !path.endsWith("/cancel")) {
                problem(operation, HttpStatus.SERVICE_UNAVAILABLE);
                if (path.contains("/imports/")) {
                    operation.getRequestBody().setRequired(true);
                    problem(operation, HttpStatus.CONTENT_TOO_LARGE);
                }
            }
        }
    }

    /** 公开媒体可缓存，审核预览和头像禁止浏览器保存副本。 */
    private static void documentBrowserReads(String path, Operation operation) {
        if (path.startsWith("/api/v1/review/")
                && (path.endsWith("/real-shots/{mediaId}/{variant}")
                        || path.endsWith("/evidences/{assetId}/content"))) {
            documentFileRead(operation, "no-store", "已授权的文件片段");
        }
        if ("getLocalPublicMedia".equals(operation.getOperationId())) {
            documentFileRead(operation, "max-age=31536000, public, immutable", "公开文件片段");
            var nosniff = new Header().schema(new StringSchema().example("nosniff"));
            operation.getResponses().get("200").addHeaderObject("X-Content-Type-Options", nosniff);
            operation.getResponses().get("206").addHeaderObject("X-Content-Type-Options", nosniff);
            problem(operation, HttpStatus.SERVICE_UNAVAILABLE);
        }
        if (path.equals("/api/v1/public/ping")) {
            operation.getResponses().get("200").addHeaderObject("X-XSRF-TOKEN", new Header()
                    .description("仅对通过 CORS 白名单的跨域握手返回。写请求同时携带 Cookie 并回传此值。")
                    .schema(new StringSchema()));
        }
        if (path.equals("/api/v1/public/avatars/{avatarId}")) {
            ApiResponse png = operation.getResponses().get("200");
            png.getContent().get("image/png").setSchema(new StringSchema().format("binary"));
            png.addHeaderObject("Cache-Control", new Header().schema(new StringSchema().example("no-store")));
        }
    }

    /** 写请求包含匿名入口，仍需声明 SPA CSRF 和对应的拒绝响应。 */
    private static void documentAccess(String path, boolean write, Operation operation) {
        boolean member = !path.startsWith("/api/v1/public/");
        var requirement = new SecurityRequirement();
        if (member) {
            requirement.addList(SESSION);
        }
        if (write) {
            requirement.addList(CSRF);
        }
        if (!requirement.isEmpty()) {
            operation.addSecurityItem(requirement);
        }

        problem(operation, HttpStatus.BAD_REQUEST);
        problem(operation, HttpStatus.INTERNAL_SERVER_ERROR);
        if (member || path.endsWith("/login"))
            problem(operation, HttpStatus.UNAUTHORIZED);
        if (write || path.startsWith("/api/v1/review/") || path.startsWith("/api/v1/admin/")) {
            problem(operation, HttpStatus.FORBIDDEN);
        }
    }

    /** 单资源操作按路由补充不存在、状态冲突和注册限流响应。 */
    private static void documentResourceErrors(String path, HttpMethod method, Operation operation) {
        if (path.contains("{")
                || (method == HttpMethod.PATCH && (path.endsWith("/order") || path.endsWith("/pin-order")))
                || path.startsWith("/api/v1/public/regions")
                || path.startsWith("/api/v1/public/collections") || path.startsWith("/api/v1/public/listings")) {
            problem(operation, HttpStatus.NOT_FOUND);
        }
        if (WRITES.contains(method) && (path.endsWith("/claim") || path.endsWith("/bids") || path.endsWith("/bind")
                || path.startsWith("/api/v1/review/") || path.startsWith("/api/v1/admin/")
                || path.endsWith("/register") || path.endsWith("/reports") || PROFILE_WRITES.contains(path))) {
            problem(operation, HttpStatus.CONFLICT);
        }
        if (path.endsWith("/register")) {
            problem(operation, HttpStatus.SERVICE_UNAVAILABLE);
            problem(operation, HttpStatus.TOO_MANY_REQUESTS);
            operation.getResponses().get("429").addHeaderObject("Retry-After", new Header()
                    .description("再次尝试注册前应等待的秒数").schema(new IntegerSchema().format("int64")));
        }
    }

    /** 上传路径各自声明可接受的文件类型、请求体和存储异常。 */
    private static void documentUploads(String path, HttpMethod method, Operation operation) {
        if (method == HttpMethod.POST && (path.endsWith("/media/review-evidences")
                || path.equals("/api/v1/admin/listings/{listingId}/real-shots")
                || path.equals(AdminWriteDocumentation.PUBLIC_UPLOAD))) {
            problem(operation, HttpStatus.CONTENT_TOO_LARGE);
        }
        if (path.endsWith("/listings/import-media/member")) {
            operation.getRequestBody().setRequired(true);
            problem(operation, HttpStatus.CONTENT_TOO_LARGE);
            problem(operation, HttpStatus.SERVICE_UNAVAILABLE);
        }
        if (path.equals(AdminWriteDocumentation.PUBLIC_UPLOAD)) {
            operation.getRequestBody().setRequired(true);
            problem(operation, HttpStatus.SERVICE_UNAVAILABLE);
        }
        if (method == HttpMethod.PUT && path.equals("/api/v1/me/avatar")) {
            operation.getRequestBody().setRequired(true);
            problem(operation, HttpStatus.CONTENT_TOO_LARGE);
            problem(operation, HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        }
    }

    /** 逐项提交的接口通过 200 明细表达对象缺失和版本冲突，整批预检和授权仍使用请求级错误。 */
    private static boolean documentBatchResult(Operation operation) {
        ApiResponse ok = operation.getResponses().get("200");
        if (ok == null || ok.getContent() == null)
            return false;
        MediaType json = ok.getContent().get("application/json");
        if (json == null || json.getSchema() == null
                || !"#/components/schemas/BatchOperationResult".equals(json.getSchema().get$ref()))
            return false;
        // 两项人工确认约束整批档案，任一未通过时不会进入逐项事务。
        if ("batchVerifyReviewListings".equals(operation.getOperationId())) {
            problem(operation, HttpStatus.CONFLICT);
        }
        String order = "batchSettleAdminRankings".equals(operation.getOperationId()) ? "UTC 日期升序" : "请求顺序";
        ok.setDescription("按" + order + "返回每项目标的提交结果，含失败项时仍返回 200。");
        return true;
    }

    /** 附件由 Servlet 流直接写出，显式描述查询参数可选值及两种成功媒体类型。 */
    private static void documentExportDownload(Operation operation) {
        var formats = new StringSchema();
        formats.setEnum(Arrays.stream(ExportFormat.values()).map(ExportFormat::extension).toList());
        formats.setDefault(ExportFormat.CSV.extension());
        operation.getParameters().stream().filter(parameter -> parameter.getName().equals("format"))
                .findFirst().orElseThrow().setSchema(formats);
        var binary = new MediaType().schema(new StringSchema().format("binary"));
        operation.getResponses().addApiResponse("200", new ApiResponse()
                .description("默认下载带 UTF-8 BOM 的 CSV，format=xlsx 下载工作簿。同步上限默认 10,000 条，超限返回 400 BUSINESS_ERROR。")
                .content(new Content().addMediaType(AdminExportResponses.CSV, binary)
                        .addMediaType(AdminExportResponses.XLSX, binary))
                .addHeaderObject("Content-Disposition", new Header().description("附件及台账文件名").schema(new StringSchema()))
                .addHeaderObject("Cache-Control", new Header().schema(new StringSchema().example("no-store")))
                .addHeaderObject("X-Content-Type-Options", new Header().schema(new StringSchema().example("nosniff"))));
    }

    /** 任务成品按提交格式返回，导入回执始终为可分表的工作簿。 */
    private static void documentTransferDownload(Operation operation, boolean result) {
        var binary = new MediaType().schema(new StringSchema().format("binary"));
        var types = new Content().addMediaType(AdminExportResponses.XLSX, binary);
        if (result)
            types.addMediaType(AdminExportResponses.CSV, binary);
        operation.getResponses().addApiResponse("200", new ApiResponse().description("已授权的任务附件")
                .content(types)
                .addHeaderObject("Content-Disposition", new Header().schema(new StringSchema()))
                .addHeaderObject("Cache-Control", new Header().schema(new StringSchema().example("no-store")))
                .addHeaderObject("X-Content-Type-Options", new Header().schema(new StringSchema().example("nosniff"))));
    }

    /** MVC 根据 Range 返回完整资源或字节区间，两种响应共用端点实际声明的媒体类型。 */
    private static void documentFileRead(Operation operation, String cacheControl, String rangeDescription) {
        ApiResponse full = operation.getResponses().get("200");
        Content binary = full.getContent();
        binary.values().forEach(media -> media.setSchema(new StringSchema().format("binary")));
        var cache = new Header().schema(new StringSchema().example(cacheControl));
        full.addHeaderObject("Cache-Control", cache);
        operation.addParametersItem(new HeaderParameter().name("Range").schema(new StringSchema())
                .description("可选字节范围，如 bytes=0-1023。"));
        operation.getResponses().addApiResponse("206", new ApiResponse().description(rangeDescription)
                .content(binary).addHeaderObject("Cache-Control", cache)
                .addHeaderObject("Content-Range", new Header().schema(new StringSchema())));
    }

    private static void problem(Operation operation, HttpStatus status) {
        String code = Integer.toString(status.value());
        ApiResponse response = new ApiResponse().description(status.getReasonPhrase()).content(new Content()
                .addMediaType("application/problem+json", new MediaType().schema(
                        new Schema<>().$ref("#/components/schemas/" + ApiProblemSchema.NAME))));
        operation.getResponses().putIfAbsent(code, response);
    }
}
