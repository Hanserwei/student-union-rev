package com.studentunion.catalog.domain;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.jdbc.core.mapping.AggregateReference;

import com.studentunion.catalog.domain.collection.ListingCollection;
import com.studentunion.catalog.domain.collection.RuleMode;
import com.studentunion.catalog.domain.tag.Tag;
import com.studentunion.catalog.domain.tag.TagGroup;
import com.studentunion.shared.domain.CityCode;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("字典和专区独立调整展示序号")
class CatalogDisplayOrderTests {
    @Test
    @DisplayName("分组调整位置保留启用状态和选择方式")
    void reorderGroup() {
        var group = new TagGroup(UUID.randomUUID(), "topic", "主题", true, 1, false);

        group.reorder(9);

        assertThat(group).extracting("sortOrder", "enabled", "multiSelect").containsExactly(9, false, true);
    }

    @Test
    @DisplayName("移动标签位置保留分组、启用与快捷筛选设置")
    void reorderTag() {
        UUID group = UUID.randomUUID();
        var tag = new Tag(UUID.randomUUID(), AggregateReference.to(group), "topic", "主题", "", null, true, 1, false);

        tag.reorder(3);

        assertThat(tag.belongsTo(group)).isTrue();
        assertThat(tag).extracting("sortOrder", "enabled", "quickFilter").containsExactly(3, false, true);
    }

    @Test
    @DisplayName("已发布专区重排后继续使用相同的入口和选入规则")
    void reorderCollection() {
        var collection = new ListingCollection(UUID.randomUUID(), new CityCode("cd"), "topics", "主题", "", null, RuleMode.MANUAL, 1);
        collection.publish();

        collection.reorder(2);

        assertThat(collection).extracting("sortOrder", "publishStatus", "ruleMode", "slug")
                .containsExactly(2, PublishStatus.PUBLISHED, RuleMode.MANUAL, "topics");
    }
}
