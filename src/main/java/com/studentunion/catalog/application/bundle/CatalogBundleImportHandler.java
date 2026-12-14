package com.studentunion.catalog.application.bundle;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.application.bundle.input.BundleFields;
import com.studentunion.catalog.application.bundle.input.BundleListing;
import com.studentunion.catalog.application.bundle.input.BundleMediaInput;
import com.studentunion.catalog.application.bundle.input.CatalogBundleManifest;
import com.studentunion.catalog.application.bundle.input.CatalogBundleParser;
import com.studentunion.catalog.application.bundle.media.BundleMediaMode;
import com.studentunion.catalog.application.bundle.media.BundleMediaService;
import com.studentunion.catalog.domain.listing.DistrictId;
import com.studentunion.catalog.domain.listing.Listing;
import com.studentunion.catalog.domain.listing.ListingRepository;
import com.studentunion.catalog.domain.profile.ListingContact;
import com.studentunion.catalog.domain.profile.ListingMedia;
import com.studentunion.catalog.domain.profile.ListingOffer;
import com.studentunion.catalog.domain.profile.ListingProfile;
import com.studentunion.catalog.infrastructure.bundle.BundleCodeReader;
import com.studentunion.catalog.infrastructure.bundle.BundleSource;
import com.studentunion.region.DistrictImportPort;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.transfer.FileImportHandler;
import com.studentunion.shared.transfer.FileImportSession;
import com.studentunion.shared.transfer.ImportRejection;
import com.studentunion.shared.transfer.ImportRow;
import com.studentunion.shared.transfer.TransferFormat;

/** 字典一次补齐，每条档案与其全部子项、暂存认领、媒体补偿和任务进度共享独立事务。 */
@Component
final class CatalogBundleImportHandler implements FileImportHandler {
    private final BundleDictionaryService dictionaries;
    private final BundleCodeReader codes;
    private final BundleMediaService media;
    private final ListingRepository listings;
    private final DistrictImportPort districts;

    CatalogBundleImportHandler(BundleDictionaryService dictionaries, BundleCodeReader codes,
            BundleMediaService media, ListingRepository listings, DistrictImportPort districts) {
        this.dictionaries = dictionaries;
        this.codes = codes;
        this.media = media;
        this.listings = listings;
        this.districts = districts;
    }

    /** 任务标识与模板路径使用同一稳定数据集名。 */
    @Override
    public String dataset() { return "catalog-bundle"; }

    /** 不将联系方式、私有标识或原始 JSON 写入回执。 */
    @Override
    public List<String> headers() { return List.of("sourceRef", "displayCode"); }

    /** 仅接收清单或标准单卷资料包。 */
    @Override
    public Set<TransferFormat> formats() { return Set.of(TransferFormat.JSON, TransferFormat.ZIP); }

    /** 预检开关及覆盖参数在入队前校验。 */
    @Override
    public Map<String, String> options(Map<String, String> parameters) {
        return CatalogBundleManifest.overrides(parameters);
    }

    /** 示例与实际提交使用同一版清单协议。 */
    @Override
    public Resource template() { return new ClassPathResource("catalog/manifest.json"); }

    /** 文件级错误也进入标准回执，防止结构有误时只有不可下载的后台异常。 */
    @Override
    public void read(Path input, FileImportSession session) throws IOException {
        try (BundleSource source = BundleSource.open(input, session.format() == TransferFormat.ZIP)) {
            CatalogBundleManifest manifest = CatalogBundleParser.manifest(source, session.options());
            BundleDictionaries resolved = session.commit(0, () -> dictionaries.resolve(manifest));
            var run = new BundleImportRun(session, manifest, source, resolved);
            CatalogBundleParser.listings(source, (index, row) -> process(run, index, row));
            for (String issue : source.remainingIssues()) {
                session.reject(new ImportRejection(new ImportRow(1, 1, List.of("assets/", "")), issue));
            }
        } catch (BusinessException | ResourceNotFoundException | IllegalArgumentException failure) {
            session.reject(new ImportRejection(new ImportRow(1, 1, List.of("manifest.json", "")),
                    BundleChecks.reason(failure)));
        }
    }

    /** 一个失败行先整体回滚，再由回执事务记录拒绝原因；处理中断、存储故障和取消交给任务中心。 */
    private void process(BundleImportRun run, int index, JsonNode row) {
        try {
            var input = new BundleListing(new BundleFields(row));
            Set<String> requested = input.codes();
            List<BundleMediaInput> files = input.fields().objects("media").stream().map(BundleMediaInput::parse)
                    .toList();
            Set<UUID> staged = run.session.commit(1, () -> save(run, input, requested, files));
            run.accepted(requested, staged);
        } catch (RuntimeException failure) {
            var location = new ImportRow(1, index, List.of(label(row, "sourceRef"), label(row, "displayCode")));
            run.session.reject(new ImportRejection(location, BundleChecks.reason(failure)));
        }
    }

    /** 预检继续检查独立的媒体问题；正式写入在基本资料有误时不应创建任何文件。 */
    private Set<UUID> save(BundleImportRun run, BundleListing input, Set<String> requested,
            List<BundleMediaInput> files) {
        var checks = new BundleChecks();
        CatalogBundleManifest manifest = run.manifest;
        Optional<Set<UUID>> staged = checks.read(() -> {
            Set<UUID> claims = run.available(requested, files);
            if (manifest.dryRun() || !files.isEmpty()) {
                codes.requireAvailable(manifest.cityCode(), requested);
            }
            return claims;
        });
        Optional<DistrictId> district = checks
                .read(() -> run.dictionaries.district(input.fields(), manifest.fallbackDistrictCode()));
        Optional<Set<UUID>> tags = checks.read(() -> run.dictionaries.tags(input.fields()));
        Optional<ListingProfile> profile = checks.read(input::profile);
        Optional<Set<ListingOffer>> offers = checks.read(input::offers);
        Optional<Set<ListingContact>> contacts = checks.read(input::contacts);
        Optional<AvailabilityStatus> availability = checks.read(input::availability);

        BundleMediaMode mode = mediaMode(checks, manifest);
        Optional<Set<ListingMedia>> gallery = checks
                .read(() -> media.resolve(files, run.source, manifest.mediaPolicy(), run.session.createdBy(), mode));
        checks.requireValid();

        Listing draft = Listing.draft(manifest.cityCode(), input.fields().required("displayCode"),
                district.orElseThrow(), profile.orElseThrow());
        draft.changeAvailability(availability.orElseThrow());
        draft.rememberLegacyCodes(requested);
        draft.replaceTags(tags.orElseThrow());
        draft.replaceOffers(offers.orElseThrow());
        draft.replaceContacts(contacts.orElseThrow());
        draft.replaceMedia(gallery.orElseThrow());
        // 迁移不登记首次入队事件，避免逐条触发 Telegram 通知和日常运营审计。
        if (!manifest.dryRun()) {
            // 并发占号或目录停用均须回滚本行媒体，锁内不再读取或上传原件。
            codes.lockAndCheck(manifest.cityCode(), requested);
            districts.lockEnabledDistrict(manifest.cityCode(), district.orElseThrow().value());
            listings.save(draft);
        }
        return staged.orElseThrow();
    }

    /** 基础资料无效的行在正式执行中不会打开媒体流，预检仅补充独立的引用错误。 */
    private static BundleMediaMode mediaMode(BundleChecks checks, CatalogBundleManifest manifest) {
        if (manifest.dryRun()) {
            return checks.valid() ? BundleMediaMode.PREVIEW : BundleMediaMode.CHECK_ONLY;
        }
        checks.requireValid();
        return BundleMediaMode.IMPORT;
    }

    private static String label(JsonNode row, String name) {
        return row.path(name).isString() ? row.path(name).asString() : "";
    }
}
