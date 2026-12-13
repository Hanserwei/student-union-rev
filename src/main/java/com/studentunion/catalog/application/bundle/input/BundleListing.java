package com.studentunion.catalog.application.bundle.input;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.domain.CatalogPath;
import com.studentunion.catalog.domain.profile.ContactChannel;
import com.studentunion.catalog.domain.profile.ListingContact;
import com.studentunion.catalog.domain.profile.ListingOffer;
import com.studentunion.catalog.domain.profile.ListingProfile;
import com.studentunion.shared.error.BusinessException;

/**
 * 单行可编辑资料，sourceRef 只用于回执定位。核验结果、时间、版本和发布状态没有输入映射。
 * @param fields 当前行的白名单字段
 */
public record BundleListing(BundleFields fields) {
    /** 别名、报价及联系方式只开放业务输入，主键、可用性和次序由服务端确定。 */
    public BundleListing {
        fields.only("sourceRef", "displayCode", "districtCode", "districtName", "stageName", "landmark",
                "profileSummary",
                "age", "heightCm", "weightDescription", "cupDescription", "serviceDescription", "verifiedBadge",
                "publicVerifiedOn", "availabilityStatus", "tagCodes", "tagNames", "aliasCodes", "offers", "contacts",
                "media");
        fields.text("sourceRef");
    }

    /** 展示编号与历史别名共用同城命名空间，重复时拒绝整行。 */
    public Set<String> codes() {
        Set<String> codes = new LinkedHashSet<>();
        codes.add(CatalogPath.displayCode(fields.required("displayCode")));
        for (String alias : fields.strings("aliasCodes")) {
            if (!codes.add(CatalogPath.segment(alias)))
                throw new BusinessException("本行展示编号与历史别名重复");
        }
        return codes;
    }

    /** 新档案未声明营业状态时沿用草稿的休息状态。 */
    public AvailabilityStatus availability() {
        return fields.node().has("availabilityStatus")
                ? fields.choice("availabilityStatus", AvailabilityStatus.class)
                : AvailabilityStatus.RESTING;
    }

    /** 公开徽标和日期与审核状态独立，年龄及身高复用领域约束。 */
    public ListingProfile profile() {
        String date = fields.text("publicVerifiedOn");
        try {
            return new ListingProfile(fields.required("stageName"), fields.description("landmark"),
                    fields.description("profileSummary"), fields.integer("age"),
                    fields.description("serviceDescription"), fields.flag("verifiedBadge", false),
                    fields.integer("heightCm"), fields.text("weightDescription"), fields.text("cupDescription"),
                    date == null ? null : LocalDate.parse(date));
        } catch (DateTimeParseException invalid) {
            throw new BusinessException("publicVerifiedOn 须为有效的 YYYY-MM-DD 日期");
        }
    }

    /** 报价按输入顺序分配展示位置，缺省币种为 CNY。 */
    public Set<ListingOffer> offers() {
        Set<ListingOffer> offers = new HashSet<>();
        for (BundleFields offer : fields.objects("offers")) {
            offer.only("label", "priceAmount", "currency", "serviceCount", "durationMinutes");
            offers.add(new ListingOffer(UUID.randomUUID(), offer.required("label"), offer.integer("priceAmount", 0),
                    Objects.requireNonNullElse(offer.text("currency"), "CNY"), offer.integer("serviceCount", 1),
                    offer.integer("durationMinutes"), offers.size()));
        }
        return offers;
    }

    /** 只有非空白的合法 HTTPS 链接可以启用联系入口。 */
    public Set<ListingContact> contacts() {
        Set<ListingContact> contacts = new HashSet<>();
        for (BundleFields contact : fields.objects("contacts")) {
            contact.only("channel", "displayLabel", "externalUrl");
            String url = contact.text("externalUrl");
            boolean available = url != null && !url.isBlank();
            contacts.add(new ListingContact(UUID.randomUUID(), contact.choice("channel", ContactChannel.class),
                    contact.required("displayLabel"), available ? url : null, available, contacts.size()));
        }
        return contacts;
    }
}
