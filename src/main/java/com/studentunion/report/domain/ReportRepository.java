package com.studentunion.report.domain;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.repository.Repository;

import com.studentunion.shared.domain.CityCode;

/** 通过乐观锁保存报告并在保存的事务中发布领域事件。 */
public interface ReportRepository extends Repository<Report, UUID> {

    /** 保存新报告或已审核的当前版本。 */
    Report save(Report report);

    /** 管理员用全站唯一标识定位运营目标，城市由聚合提供。 */
    Optional<Report> findById(UUID id);

    /** 按已授权的城市和对象标识读取，防止同一审核命令作用于异城报告。 */
    Optional<Report> findByIdAndCityCode(UUID id, CityCode cityCode);
}
