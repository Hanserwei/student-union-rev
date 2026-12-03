package com.studentunion.content.domain.announcement;

import java.util.UUID;

import org.springframework.data.repository.CrudRepository;

/** 公告写仓储，保存时校验聚合版本及同步其所有从属数据。 */
public interface AnnouncementRepository extends CrudRepository<Announcement, UUID> {
}
