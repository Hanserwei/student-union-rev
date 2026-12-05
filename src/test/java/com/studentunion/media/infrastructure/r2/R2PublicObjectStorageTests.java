package com.studentunion.media.infrastructure.r2;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import software.amazon.awssdk.services.s3.S3Client;

import com.studentunion.media.PublicObjectUpload;
import com.studentunion.media.StoredPublicObject;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ServiceUnavailableException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("R2 公开对象的签名 HTTP 契约")
class R2PublicObjectStorageTests {
    private static final String BUCKET = "public-media";
    private static final String PUBLIC_BASE = "https://media.example.org/assets/";
    private static final String KEY = "content-cover/2026/12/a8944781-84bb-43eb-b17e-3a9023e21664.png";
    private static final byte[] PNG = HexFormat.of().parseHex("89504e470d0a1a0a");
    private final Queue<ReceivedRequest> received = new ConcurrentLinkedQueue<>();
    private HttpServer server;
    private S3Client client;
    private R2PublicObjectStorage storage;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        var endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        var properties = new R2StorageProperties("0123456789abcdef0123456789abcdef", BUCKET,
                "test-access-key", "test-secret-key");
        client = R2StorageAutoConfiguration.clientBuilder(properties).endpointOverride(endpoint).build();
        storage = new R2PublicObjectStorage(client, BUCKET, PUBLIC_BASE);
    }

    @AfterEach
    void stop() {
        client.close();
        server.stop(0);
    }

    @Test
    @DisplayName("单次签名 PUT 向独占 Bucket 发送精确字节和识别后的 MIME，回执使用公开域名")
    void uploadsToBucketAndReturnsCdnUrl() {
        respond(200, "");

        StoredPublicObject result = storage.put(upload());

        assertThat(result).isEqualTo(new StoredPublicObject(KEY, PUBLIC_BASE + KEY));
        assertThat(received).singleElement().satisfies(request -> {
            assertThat(request.method()).isEqualTo("PUT");
            assertThat(request.path()).isEqualTo("/" + BUCKET + "/" + KEY);
            assertThat(request.content()).containsExactly(PNG);
            assertThat(request.headers().getFirst("Content-Type")).isEqualTo("image/png");
            assertThat(request.headers().getFirst("Content-Length")).isEqualTo(String.valueOf(PNG.length));
            assertThat(request.headers().getFirst("If-None-Match")).isEqualTo("*");
            assertThat(request.headers().getFirst("Cache-Control")).contains("immutable");
            assertThat(request.headers().getFirst("Authorization"))
                    .startsWith("AWS4-HMAC-SHA256 ").contains("/auto/s3/aws4_request");
            assertThat(request.headers().getFirst("x-amz-acl")).isNull();
        });
    }

    @ParameterizedTest
    @CsvSource({"412,PreconditionFailed", "409,ConditionalRequestConflict"})
    @DisplayName("有条件的创建发生冲突时返回领域冲突，保留其他写入者的对象")
    void detectsConditionalConflicts(int status, String code) {
        respond(status, code);

        assertThatThrownBy(() -> storage.put(upload())).isInstanceOf(ConflictException.class);

        assertThat(received).extracting(ReceivedRequest::method).containsExactly("PUT");
    }

    @ParameterizedTest
    @CsvSource({"403,AccessDenied", "404,NoSuchBucket", "409,TooMuchConcurrency", "503,ServiceUnavailable"})
    @DisplayName("上游拒绝、桶配置故障与限流统一转为脱敏 503，写入结果不明时不重放")
    void rejectsOtherUploadFailures(int status, String code) {
        respond(status, code);

        assertThatThrownBy(() -> storage.put(upload())).isInstanceOf(ServiceUnavailableException.class)
                .hasMessage("R2 公开媒体存储暂不可用").hasNoCause();

        assertThat(received).extracting(ReceivedRequest::method).containsExactly("PUT");
    }

    @ParameterizedTest
    @CsvSource({"204,''", "404,NoSuchKey"})
    @DisplayName("补偿直接删除服务端键，键已不存在时同样完成清理")
    void deletesWithoutLookingUpObject(int status, String code) {
        respond(status, code);

        storage.delete(KEY);

        assertThat(received).singleElement().satisfies(request -> {
            assertThat(request.method()).isEqualTo("DELETE");
            assertThat(request.path()).isEqualTo("/" + BUCKET + "/" + KEY);
        });
    }

    @Test
    @DisplayName("补偿时 Bucket 缺失返回 503")
    void missingBucketFailsDeletion() {
        respond(404, "NoSuchBucket");

        assertThatThrownBy(() -> storage.delete(KEY)).isInstanceOf(ServiceUnavailableException.class)
                .hasMessage("R2 公开媒体存储暂不可用").hasNoCause();
    }

    @Test
    @DisplayName("不属于公开命名空间的删除在访问 R2 前被拒绝")
    void rejectsForeignKeysBeforeDelete() {
        respond(204, "");

        assertThatThrownBy(() -> storage.delete("../private/file"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(received).isEmpty();
    }

    private static PublicObjectUpload upload() {
        return new PublicObjectUpload(KEY, "image/png", PNG.length, new ByteArrayInputStream(PNG));
    }

    /** 使用真实客户端签名和传输，请求仅发送到本机测试端口。 */
    private void respond(int status, String code) {
        server.createContext("/", exchange -> {
            try (HttpExchange request = exchange) {
                received.add(new ReceivedRequest(request.getRequestMethod(), request.getRequestURI().getRawPath(),
                        request.getRequestHeaders(), request.getRequestBody().readAllBytes()));
                if (code.isEmpty()) {
                    request.sendResponseHeaders(status, -1);
                } else {
                    byte[] body = ("<Error><Code>" + code + "</Code><Message>upstream-diagnostic</Message></Error>")
                            .getBytes(StandardCharsets.UTF_8);
                    request.getResponseHeaders().set("Content-Type", "application/xml");
                    request.sendResponseHeaders(status, body.length);
                    request.getResponseBody().write(body);
                }
            }
        });
    }

    private record ReceivedRequest(String method, String path, Headers headers, byte[] content) {}
}
