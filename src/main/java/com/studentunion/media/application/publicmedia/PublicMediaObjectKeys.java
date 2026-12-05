package com.studentunion.media.application.publicmedia;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

import com.studentunion.shared.domain.PublicMediaUsage;
import com.studentunion.shared.media.MediaFileFormat;

/** 仅接受白名单用途和已核验格式；UTC 月份便于后续按月盘点未引用的公开对象。 */
final class PublicMediaObjectKeys {
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("uuuu/MM", Locale.ROOT)
            .withZone(ZoneOffset.UTC);

    private PublicMediaObjectKeys() {}

    static String generate(PublicMediaUsage usage, Instant instant, MediaFileFormat format) {
        return usage.directory() + "/" + MONTH.format(instant) + "/" + UUID.randomUUID() + "." + format.extension();
    }
}
