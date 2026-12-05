package com.studentunion.media.application.publicmedia;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.util.unit.DataSize;

import com.studentunion.media.PublicObjectStorage;
import com.studentunion.media.PublicObjectUpload;
import com.studentunion.media.StoredPublicObject;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PublicMediaUrl;
import com.studentunion.shared.domain.PublicMediaUsage;
import com.studentunion.shared.error.ServiceUnavailableException;
import com.studentunion.shared.media.UploadMediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("公开上传的适配器回执与故障契约")
class PublicMediaAdapterReceiptTests {
    private static final String CDN = "https://cdn.example.org";
    private static final CurrentUser ADMIN = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));
    private static final ByteArrayResource IMAGE = new ByteArrayResource(HexFormat.of().parseHex("89504e470d0a1a0a"));
    private final PublicObjectStorage storage = mock(PublicObjectStorage.class);
    private final PublicMediaUploadAudit audit = mock(PublicMediaUploadAudit.class);

    @ParameterizedTest
    @CsvSource({"local,https://cdn.example.org", "r2,", "r2,https://cdn.example.org"})
    @DisplayName("显式基址或非本地 provider 返回本站相对路径时拒绝交付并清理已写对象")
    void rejectsLocalPathFromExternalOrigin(String provider, @Nullable String base) {
        when(storage.put(any())).thenAnswer(call -> {
            PublicObjectUpload command = call.getArgument(0);
            return new StoredPublicObject(command.objectKey(), PublicMediaUrl.LOCAL_PATH_PREFIX + command.objectKey());
        });

        assertThatThrownBy(() -> upload(provider, base)).isInstanceOf(ServiceUnavailableException.class);

        verifyCompensation();
    }

    @ParameterizedTest
    @ValueSource(strings = {"?expires=123&signature=opaque", "#section", "?", "#"})
    @DisplayName("适配器生成的地址带有查询或片段时补偿对象，拒绝向表单交付")
    void rejectsEphemeralUrls(String suffix) {
        when(storage.put(any())).thenAnswer(call -> {
            PublicObjectUpload command = call.getArgument(0);
            return new StoredPublicObject(command.objectKey(), CDN + "/" + command.objectKey() + suffix);
        });

        assertThatThrownBy(() -> upload("r2", CDN)).isInstanceOf(ServiceUnavailableException.class);

        verifyCompensation();
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://cdn.example.org/media.png", "https://user:secret@cdn.example.org/media.png"})
    @DisplayName("厂商返回 HTTP 或嵌入凭据的地址时补偿已写入的对象")
    void rejectsUnsafeAbsoluteUrls(String url) {
        when(storage.put(any())).thenAnswer(call -> {
            PublicObjectUpload command = call.getArgument(0);
            return new StoredPublicObject(command.objectKey(), url);
        });

        assertThatThrownBy(() -> upload("r2", CDN)).isInstanceOf(ServiceUnavailableException.class)
                .hasMessage("公开存储未返回可用的永久地址");

        verifyCompensation();
    }

    @Test
    @DisplayName("外部适配器可交付厂商独立的永久 HTTPS 地址")
    void acceptsPermanentHttps() {
        when(storage.put(any())).thenAnswer(call -> {
            PublicObjectUpload command = call.getArgument(0);
            return new StoredPublicObject(command.objectKey(), CDN + "/" + command.objectKey());
        });

        PublicMediaUploadResult result = upload("r2", CDN);

        assertThat(result.url()).isEqualTo(CDN + "/" + result.objectKey());
        verify(storage, never()).delete(any());
    }

    @Test
    @DisplayName("未映射的厂商 I/O 异常只向客户端报告存储不可用，服务端保留原因")
    void mapsUnexpectedProviderFailure() {
        var failure = new UncheckedIOException(new IOException("厂商连接失败"));
        when(storage.put(any())).thenThrow(failure);

        assertThatThrownBy(() -> upload("r2", CDN)).isInstanceOf(ServiceUnavailableException.class)
                .hasMessage("公开媒体存储暂时不可用").hasCause(failure);

        verify(storage, never()).delete(any());
        verifyNoInteractions(audit);
    }

    private PublicMediaUploadResult upload(String provider, @Nullable String base) {
        var properties = new PublicStorageProperties(provider, base, DataSize.ofMegabytes(10), DataSize.ofMegabytes(50),
                Path.of("public-media"));
        var service = new PublicMediaUploadService(properties, storage, audit, Clock.systemUTC());
        return service.upload(IMAGE, null, UploadMediaType.IMAGE, PublicMediaUsage.LISTING_PUBLIC, ADMIN);
    }

    private void verifyCompensation() {
        ArgumentCaptor<PublicObjectUpload> command = ArgumentCaptor.forClass(PublicObjectUpload.class);
        verify(storage).put(command.capture());
        verify(storage).delete(command.getValue().objectKey());
        verifyNoInteractions(audit);
    }
}
