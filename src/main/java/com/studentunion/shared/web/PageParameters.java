package com.studentunion.shared.web;

import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;

/** 将客户端提供的页码与页长适配为领域分页条件，复用其偏移上限。 */
public final class PageParameters {

    private PageParameters() {
    }

    /**
     * 按零基页码建立查询。
     * @throws BusinessException 客户端超出分页边界，对应 HTTP 400
     */
    public static PageQuery of(int page, int size) {
        try {
            return PageQuery.of(page, size);
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, invalid.getMessage());
        }
    }
}
