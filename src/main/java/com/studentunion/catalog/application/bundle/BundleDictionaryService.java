package com.studentunion.catalog.application.bundle;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.jdbc.core.mapping.AggregateReference;
import org.springframework.stereotype.Service;

import com.studentunion.catalog.application.bundle.input.BundleFields;
import com.studentunion.catalog.application.bundle.input.CatalogBundleManifest;
import com.studentunion.catalog.domain.tag.Tag;
import com.studentunion.catalog.domain.tag.TagGroup;
import com.studentunion.catalog.domain.tag.TagGroupRepository;
import com.studentunion.catalog.domain.tag.TagRepository;
import com.studentunion.catalog.infrastructure.bundle.BundleDictionaryReader;
import com.studentunion.catalog.infrastructure.bundle.BundleTag;
import com.studentunion.region.DistrictImportPort;
import com.studentunion.region.DistrictSeed;
import com.studentunion.region.DistrictSummary;
import com.studentunion.shared.error.BusinessException;

/** 只在字典初始化事务内构造一次索引。既有编码的名称、启用状态、分组及排序均以数据库为准。 */
@Service
final class BundleDictionaryService {
    private final DistrictImportPort districts;
    private final TagGroupRepository groups;
    private final TagRepository tags;
    private final BundleDictionaryReader reader;

    BundleDictionaryService(DistrictImportPort districts, TagGroupRepository groups, TagRepository tags,
            BundleDictionaryReader reader) {
        this.districts = districts;
        this.groups = groups;
        this.tags = tags;
        this.reader = reader;
    }

    /** 标签编码全站共享，并发导入在读索引前按同一事务锁串行补缺。预检不持有写锁。 */
    BundleDictionaries resolve(CatalogBundleManifest manifest) {
        if (manifest.autoCreateDictionaries() && !manifest.dryRun())
            reader.lockForCreation();
        BundleFields input = manifest.dictionaries();
        List<DistrictSeed> seeds = input.objects("districts").stream().map(this::district).toList();
        List<DistrictSummary> resolved = districts.resolve(manifest.cityCode(),
                manifest.autoCreateDictionaries() ? seeds : List.of(), manifest.dryRun());
        var result = new BundleDictionaries(resolved);
        Map<String, UUID> groupIds = reader.groupIds();
        reader.readTags(result::addTag);
        for (BundleFields group : input.objects("tagGroups"))
            addGroup(groupIds, group, manifest);
        for (BundleFields tag : input.objects("tags"))
            addTag(result, groupIds, tag, manifest);
        return result;
    }

    private DistrictSeed district(BundleFields district) {
        district.only("code", "name", "sortOrder");
        return new DistrictSeed(district.required("code"), district.required("name"), district.integer("sortOrder", 0));
    }

    private void addGroup(Map<String, UUID> ids, BundleFields item, CatalogBundleManifest manifest) {
        item.only("code", "name", "multiSelect", "sortOrder");
        String code = item.required("code");
        boolean multiple = item.flag("multiSelect", true);
        int order = item.integer("sortOrder", 0);
        if (!manifest.autoCreateDictionaries() || ids.containsKey(code))
            return;
        UUID id = UUID.randomUUID();
        var group = new TagGroup(id, code, item.required("name"), multiple, order, true);
        if (!manifest.dryRun())
            groups.save(group);
        ids.put(code, id);
    }

    private void addTag(BundleDictionaries result, Map<String, UUID> groupsByCode, BundleFields item,
            CatalogBundleManifest manifest) {
        item.only("groupCode", "code", "name", "description", "quickFilter", "sortOrder");
        String code = item.required("code");
        boolean quickFilter = item.flag("quickFilter", false);
        int order = item.integer("sortOrder", 0);
        if (!manifest.autoCreateDictionaries() || result.containsTag(code))
            return;
        String group = item.required("groupCode");
        UUID groupId = groupsByCode.get(group);
        if (groupId == null)
            throw new BusinessException("未知标签组：" + group);
        UUID id = UUID.randomUUID();
        String name = item.required("name");
        var tag = new Tag(id, AggregateReference.to(groupId), code, name, item.description("description"),
                null, quickFilter, order, true);
        if (!manifest.dryRun())
            tags.save(tag);
        result.addTag(new BundleTag(id, group, code, name));
    }
}
