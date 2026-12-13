package com.studentunion.catalog.application.bundle;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.studentunion.catalog.application.bundle.input.BundleMediaInput;
import com.studentunion.catalog.application.bundle.input.CatalogBundleManifest;
import com.studentunion.catalog.infrastructure.bundle.BundleSource;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.transfer.FileImportSession;

/** 每个任务独享模拟占用集合，只有成功提交的行占号，避免预检和正式导入产生不同结果。 */
final class BundleImportRun {
    final FileImportSession session;
    final CatalogBundleManifest manifest;
    final BundleSource source;
    final BundleDictionaries dictionaries;
    private final Set<String> codes = new HashSet<>();
    private final Set<UUID> claims = new HashSet<>();

    BundleImportRun(FileImportSession session, CatalogBundleManifest manifest, BundleSource source,
            BundleDictionaries dictionaries) {
        this.session = session;
        this.manifest = manifest;
        this.source = source;
        this.dictionaries = dictionaries;
    }

    Set<UUID> available(Set<String> requested, List<BundleMediaInput> media) {
        for (String code : requested) {
            if (codes.contains(code))
                throw new BusinessException("批内档案编号或历史别名重复，已跳过：" + code);
        }
        Set<UUID> staged = new HashSet<>();
        for (BundleMediaInput item : media) {
            UUID id = item.stagedMemberMediaId();
            if (id != null && (claims.contains(id) || !staged.add(id)))
                throw new BusinessException("暂存实拍不能重复认领");
        }
        return staged;
    }

    void accepted(Set<String> requested, Set<UUID> staged) {
        codes.addAll(requested);
        claims.addAll(staged);
    }
}
