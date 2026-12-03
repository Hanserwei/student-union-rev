package com.studentunion.content.domain.notice;

import java.util.UUID;

import org.springframework.data.repository.CrudRepository;

/** 通知条写仓储，保存时校验聚合版本及同步其所有从属数据。 */
public interface SiteNoticeRepository extends CrudRepository<SiteNotice, UUID> {
}
