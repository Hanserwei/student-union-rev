package com.studentunion.catalog.web.admin.listing;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;

import com.studentunion.catalog.infrastructure.gallery.MemberMediaStorage;
import com.studentunion.shared.batch.testsupport.AdminBatchHttp;

/** 以独立数据库和真实私有文件验证提交边界；每个用例重新装入具有不同核验状态的档案。 */
@Sql(statements = "TRUNCATE city, tag_group, admin_audit_log CASCADE")
@Sql("/catalog/discovery.sql")
abstract class ListingBatchHttp extends AdminBatchHttp {
    @TempDir static Path root;
    @Autowired MemberMediaStorage storage;

    @DynamicPropertySource
    static void privateRoot(DynamicPropertyRegistry properties) {
        properties.add("app.catalog.member-media-root", () -> root.toString());
    }

    UUID listing(String code) {
        return jdbc.sql("SELECT id FROM listing WHERE city_code='cd' AND display_code=?").param(code).query(UUID.class).single();
    }

    UUID memberPhoto(UUID listing) {
        return jdbc.sql("SELECT id FROM listing_media WHERE listing_id=? AND access_level='MEMBER_ONLY'")
                .param(listing).query(UUID.class).single();
    }

    Path writePhoto(UUID media) throws IOException {
        byte[] image = new ClassPathResource("media/valid.png").getContentAsByteArray();
        storage.write(media, "IMAGE", new ByteArrayInputStream(image), new ByteArrayInputStream(image));
        return root.resolve(media.toString());
    }
}
