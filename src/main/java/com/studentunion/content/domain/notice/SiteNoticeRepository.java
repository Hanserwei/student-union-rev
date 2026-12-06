package com.studentunion.content.domain.notice;

import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;

import com.studentunion.shared.domain.CityCode;

/** 通知条写仓储，保存时校验聚合版本及同步其所有从属数据。 */
public interface SiteNoticeRepository extends CrudRepository<SiteNotice, UUID> {

    /** 返回当前作用域的最大展示序号，空集合返回 -1，供同事务追加。 */
    @Query("SELECT COALESCE(MAX(sort_order), -1) FROM site_notice WHERE city_code IS NOT DISTINCT FROM :city")
    int maxOrder(@Nullable CityCode city);
}
