package com.studentunion.content.domain.announcement;

import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;

import com.studentunion.shared.domain.CityCode;

/** 公告写仓储，保存时校验聚合版本及同步其所有从属数据。 */
public interface AnnouncementRepository extends CrudRepository<Announcement, UUID> {

    /** 返回当前作用域的最大展示序号，空集合返回 -1，供同事务追加。 */
    @Query("SELECT COALESCE(MAX(pin_order), -1) FROM announcement WHERE city_code IS NOT DISTINCT FROM :city AND pinned")
    int maxOrder(@Nullable CityCode city);
}
