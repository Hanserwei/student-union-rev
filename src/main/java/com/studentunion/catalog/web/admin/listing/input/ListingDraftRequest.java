package com.studentunion.catalog.web.admin.listing.input;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.application.admin.listing.ListingRevision;
import com.studentunion.catalog.domain.profile.ListingProfile;
import com.studentunion.shared.jdbc.AggregateVersions;

/**
 * 创建时仅提交显式城市及待审核资料。
 *
 * @param cityCode 档案所属城市代码，与展示编号共同确定公开导航目标
 * @param displayCode 档案在所属城市当前使用的展示编号，用于生成详情路径
 * @param districtId 档案所在行政区的标识，须与档案归属同城
 * @param profile 本次提交审核的完整公开资料，包括花名、介绍及获准展示的属性
 * @param offers 完整的报价档位列表，为空或省略时保存为空集合
 * @param contacts 完整的公开联系入口列表，为空或省略时保存为空集合
 * @param publicMedia 完整的公开媒体列表，为空或省略时清空公开图库
 * @param tagIds 要关联的标签字典标识，为空或省略时保存为空集合
 * @param expectedVersion 创建时可省略或传零，非零值将被视为版本冲突
 */
public record ListingDraftRequest(
        @NotBlank String cityCode,
        @NotBlank String displayCode,
        @NotNull UUID districtId,
        @NotNull @Valid ListingProfile profile,
        @Nullable List<@NotNull @Valid OfferInput> offers,
        @Nullable List<@NotNull @Valid ContactInput> contacts,
        @Nullable List<@NotNull @Valid PublicMediaInput> publicMedia,
        @Nullable Set<@NotNull UUID> tagIds,
        @Nullable Long expectedVersion) {

    /** 转换已验证的业务字段，子资源标识统一由服务端分配。 */
    public ListingRevision revision() {
        AggregateVersions.requireNew(expectedVersion);
        return ListingInputs.revision(cityCode, districtId, profile, offers, contacts, publicMedia, tagIds);
    }
}
