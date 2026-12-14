package com.studentunion.catalog.infrastructure.admin;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.catalog.api.CatalogCollectionBrief;
import com.studentunion.catalog.api.CatalogListingBrief;
import com.studentunion.shared.domain.CityCode;

/** 运营指令的单目标投影。以同城唯一键读取当前版本，不展开媒体、联系入口或专区规则。 */
@Repository
public class CatalogTargetReader {
    private final JdbcClient jdbc;

    CatalogTargetReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 仅按当前展示编号精确匹配，历史别名及花名不能用于写入定位。 */
    public Optional<CatalogListingBrief> listingByCode(CityCode city, String displayCode) {
        return jdbc.sql("""
                SELECT id, city_code, display_code, stage_name, availability_status,
                       publish_status, compliance_status, version
                FROM listing WHERE city_code = ? AND display_code = ?
                """).params(city.value(), displayCode).query(CatalogListingBrief.class).optional();
    }

    /** 专区重排后仍以原城市与稳定标识查找，删除或跨城时返回空。 */
    public Optional<CatalogCollectionBrief> collection(CityCode city, UUID id) {
        return jdbc.sql("""
                SELECT id, city_code, slug, title, publish_status, version
                FROM collection WHERE city_code = ? AND id = ?
                """).params(city.value(), id).query(CatalogCollectionBrief.class).optional();
    }
}
