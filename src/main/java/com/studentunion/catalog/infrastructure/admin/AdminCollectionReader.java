package com.studentunion.catalog.infrastructure.admin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.catalog.application.admin.collection.AdminCollectionDetail;
import com.studentunion.catalog.application.admin.collection.AdminCollectionRow;
import com.studentunion.catalog.application.admin.collection.CollectionRevision;
import com.studentunion.catalog.application.admin.collection.CollectionSelection;
import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.JdbcListQuery;

/** 后台读模型保留全部状态，同城约束在选入档案写入前以集合查询校验。 */
@Repository
public class AdminCollectionReader {
    private static final String COLUMNS = """
            id, city_code, slug, title, description, cover_url, rule_mode, sort_order, publish_status, version
            """;
    private final JdbcClient jdbc;

    AdminCollectionReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 筛选条件缺省时返回全站全部发布状态，排序相同使用稳定主键。 */
    public PageResult<AdminCollectionRow> list(@Nullable CityCode city, @Nullable PublishStatus status,
            PageQuery page) {
        StringBuilder scope = new StringBuilder("FROM collection WHERE true");
        Map<String, Object> params = new HashMap<>();
        if (city != null) {
            scope.append(" AND city_code = :city");
            params.put("city", city.value());
        }
        if (status != null) {
            scope.append(" AND publish_status = :status");
            params.put("status", status.name());
        }
        JdbcListQuery query = new JdbcListQuery(scope.toString(), "sort_order, id",
                sql -> jdbc.sql(sql).params(params));
        long total = query.count();
        List<AdminCollectionRow> rows = query.page(COLUMNS, page).query(AdminCollectionRow.class).list();
        return new PageResult<>(rows, page, total);
    }

    /** 返回重排批次的最新卡片，与后台分页使用同一稳定顺序。 */
    public List<AdminCollectionRow> reordered(CityCode city, List<UUID> ids) {
        return jdbc
                .sql("SELECT " + COLUMNS
                        + " FROM collection WHERE city_code = :city AND id IN (:ids) ORDER BY sort_order, id")
                .param("city", city.value()).param("ids", ids).query(AdminCollectionRow.class).list();
    }

    /** 返回指定专区的完整规则，手工项顺序与 C 端匹配时一致。 */
    public AdminCollectionDetail detail(UUID id) {
        AdminCollectionRow row = jdbc.sql("SELECT " + COLUMNS + " FROM collection WHERE id = ?")
                .param(id).query(AdminCollectionRow.class).optional()
                .orElseThrow(() -> new ResourceNotFoundException("专区不存在"));
        List<UUID> tags = jdbc.sql("SELECT tag_id FROM collection_tag WHERE collection_id = ? ORDER BY tag_id")
                .param(id).query(UUID.class).list();
        List<CollectionSelection> selected = jdbc.sql("""
                SELECT listing_id, sort_order FROM collection_listing WHERE collection_id = ? ORDER BY sort_order, listing_id
                """).param(id).query(CollectionSelection.class).list();
        return new AdminCollectionDetail(row.id(), row.cityCode(), row.slug(), row.title(), row.description(),
                row.coverUrl(), row.ruleMode(), row.sortOrder(), row.publishStatus(), row.version(), tags, selected);
    }

    /** 一次核对全组标识，档案只在指定城市计数，以相同的错误处理不存在与跨城选入。 */
    public void requireReferences(CollectionRevision edit) {
        if (!edit.manualListings().isEmpty()) {
            long matches = jdbc.sql("SELECT count(*) FROM listing WHERE city_code = :city AND id IN (:ids)")
                    .param("city", edit.city().value()).param("ids", edit.manualListings().keySet()).query(Long.class)
                    .single();
            if (matches != edit.manualListings().size()) {
                throw new BusinessException("手工选入的档案须全部属于专区城市");
            }
        }
        if (!edit.tagIds().isEmpty()) {
            long matches = jdbc.sql("SELECT count(*) FROM tag WHERE id IN (:ids)")
                    .param("ids", edit.tagIds()).query(Long.class).single();
            if (matches != edit.tagIds().size()) {
                throw new BusinessException("规则包含不存在的标签");
            }
        }
    }
}
