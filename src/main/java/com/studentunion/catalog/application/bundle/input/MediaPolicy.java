package com.studentunion.catalog.application.bundle.input;

import com.studentunion.shared.error.BusinessException;

/** 未显式指定访问级别时的分配规则。 */
public enum MediaPolicy {
    /** 第一张图片公开，其余图片和所有视频仅会员可见。 */
    COVER_PUBLIC_REST_MEMBER,
    /** 每一项均允许公开。 */
    ALL_PUBLIC;

    static MediaPolicy parse(String raw) {
        try {
            return valueOf(raw);
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException("mediaPolicy 仅支持 COVER_PUBLIC_REST_MEMBER 或 ALL_PUBLIC");
        }
    }
}
