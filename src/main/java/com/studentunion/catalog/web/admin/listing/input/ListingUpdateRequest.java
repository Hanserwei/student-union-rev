package com.studentunion.catalog.web.admin.listing.input;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.application.admin.listing.ListingRevision;
import com.studentunion.catalog.domain.profile.ListingProfile;

/**
 * 全量修订声明目标城市、行政区和上次读取的版本。
 *
 * @param cityCode 档案所属城市代码，与展示编号共同确定公开导航目标
 * @param expectedVersion 客户端读取该聚合时取得的非负版本号，用于拒绝覆盖并发修改
 * @param districtId 档案所在行政区的标识，须与档案归属同城
 * @param profile 本次提交审核的完整公开资料，包括花名、介绍及获准展示的属性
 * @param offers 完整的报价档位列表，为空或省略时保存为空集合
 * @param contacts 完整的公开联系入口列表，为空或省略时保存为空集合
 * @param publicMedia 完整的公开媒体列表，为空或省略时清空公开图库
 * @param tagIds 要关联的标签字典标识，为空或省略时保存为空集合
 */
public record ListingUpdateRequest(
        @NotBlank String cityCode,
        @NotNull @PositiveOrZero Long expectedVersion,
        @NotNull UUID districtId,
        @NotNull @Valid ListingProfile profile,
        @Nullable List<@NotNull @Valid OfferInput> offers,
        @Nullable List<@NotNull @Valid ContactInput> contacts,
        @Nullable List<@NotNull @Valid PublicMediaInput> publicMedia,
        @Nullable Set<@NotNull UUID> tagIds) {

    /** 转换已验证的业务字段，子资源标识统一由服务端分配。 */
    public ListingRevision revision() {
        return ListingInputs.revision(cityCode, districtId, profile, offers, contacts, publicMedia, tagIds);
    }
}
