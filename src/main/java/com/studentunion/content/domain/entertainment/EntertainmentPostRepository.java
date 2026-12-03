package com.studentunion.content.domain.entertainment;

import java.util.UUID;

import org.springframework.data.repository.CrudRepository;

/** 娱乐文章写仓储，保存时校验聚合版本及同步其所有从属数据。 */
public interface EntertainmentPostRepository extends CrudRepository<EntertainmentPost, UUID> {
}
