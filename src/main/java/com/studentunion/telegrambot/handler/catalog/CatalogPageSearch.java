package com.studentunion.telegrambot.handler.catalog;

import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;

/** 运营端口仅提供分页检索，按同城编号或专区标识定位单条记录时共用分页上限。 */
final class CatalogPageSearch {
    private CatalogPageSearch() {}

    /**
     * 按最大页长逐页定位，命中即停止。仅在已读完全部匹配项时返回空。
     * @throws BusinessException 到达共享偏移上限仍有尚未核对的候选
     */
    static <T> Optional<T> find(Function<PageQuery, PageResult<T>> load, Predicate<T> matches) {
        for (int page = 0; (long) page * PageQuery.MAX_SIZE <= PageQuery.MAX_OFFSET; page++) {
            PageResult<T> result = load.apply(PageQuery.of(page, PageQuery.MAX_SIZE));
            Optional<T> target = result.items().stream().filter(matches).findFirst();
            if (target.isPresent() || !result.hasNext()) {
                return target;
            }
        }
        throw new BusinessException("候选过多，已达到查询上限，请在管理台核对目标。");
    }
}
