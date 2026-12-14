package com.studentunion.media.application.publicmedia;

import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.util.unit.DataSize;

import com.studentunion.media.PublicObjectStorage;
import com.studentunion.media.PublicObjectUpload;
import com.studentunion.media.StoredPublicObject;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PublicMediaUrl;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ServiceUnavailableException;
import com.studentunion.shared.media.PublicMediaUsage;
import com.studentunion.shared.media.UploadMediaType;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("公开媒体上传补偿")
class PublicMediaUploadCompensationTests {
    private static final CurrentUser ADMIN = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));
    private static final ByteArrayResource IMAGE = new ByteArrayResource(HexFormat.of().parseHex("89504e470d0a1a0a"));
    private final PublicObjectStorage storage = mock(PublicObjectStorage.class);
    private final PublicMediaUploadAudit audit = mock(PublicMediaUploadAudit.class);

    @Test
    @DisplayName("审计事务提交失败时删除本次已上传的原图和缩略图")
    void deletesBothObjectsWhenAuditFails() {
        List<String> created = new ArrayList<>();
        when(storage.put(any())).thenAnswer(call -> {
            PublicObjectUpload object = call.getArgument(0);
            created.add(object.objectKey());
            return new StoredPublicObject(object.objectKey(), PublicMediaUrl.LOCAL_PATH_PREFIX + object.objectKey());
        });
        doThrow(new IllegalStateException("审计提交失败")).when(audit).record(any(), any(), any(), any());

        assertThatThrownBy(
                () -> service().upload(IMAGE, IMAGE, UploadMediaType.IMAGE, PublicMediaUsage.LISTING_PUBLIC, ADMIN))
                .isInstanceOf(IllegalStateException.class);

        verify(storage).delete(created.getFirst());
        verify(storage).delete(created.getLast());
    }

    @Test
    @DisplayName("原件写入冲突时不删除已有对象或记录成功审计")
    void preservesExistingObjectOnCollision() {
        when(storage.put(any())).thenThrow(new ConflictException("对象键冲突"));

        assertThatThrownBy(
                () -> service().upload(IMAGE, null, UploadMediaType.IMAGE, PublicMediaUsage.LISTING_PUBLIC, ADMIN))
                .isInstanceOf(ConflictException.class);

        verify(storage, never()).delete(any());
        verifyNoInteractions(audit);
    }

    @Test
    @DisplayName("存储回执指向其他对象时只补偿本次分配的键并拒绝交付地址")
    void rejectsReceiptForAnotherKey() {
        String unrelated = "content-cover/2026/12/" + UUID.randomUUID() + ".png";
        when(storage.put(any()))
                .thenReturn(new StoredPublicObject(unrelated, PublicMediaUrl.LOCAL_PATH_PREFIX + unrelated));

        assertThatThrownBy(
                () -> service().upload(IMAGE, null, UploadMediaType.IMAGE, PublicMediaUsage.LISTING_PUBLIC, ADMIN))
                .isInstanceOf(ServiceUnavailableException.class);

        ArgumentCaptor<PublicObjectUpload> command = ArgumentCaptor.forClass(PublicObjectUpload.class);
        verify(storage).put(command.capture());
        verify(storage).delete(command.getValue().objectKey());
        verify(storage, never()).delete(unrelated);
        verifyNoInteractions(audit);
    }

    private PublicMediaUploadService service() {
        var properties = new PublicStorageProperties("local", null, DataSize.ofMegabytes(10), DataSize.ofMegabytes(50),
                Path.of("public-media"));
        return new PublicMediaUploadService(properties, storage, audit, Clock.systemUTC());
    }
}
