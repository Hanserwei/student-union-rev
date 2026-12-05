package com.studentunion.catalog.application.admin.listing;

import java.util.Set;
import java.util.UUID;

import com.studentunion.catalog.domain.listing.DistrictId;
import com.studentunion.catalog.domain.profile.ListingContact;
import com.studentunion.catalog.domain.profile.ListingMedia;
import com.studentunion.catalog.domain.profile.ListingOffer;
import com.studentunion.catalog.domain.profile.ListingProfile;
import com.studentunion.shared.domain.CityCode;

/**
 * 一次提交覆盖的全套公开资料，私有实拍通过独立的受控文件用例写入。
 *
 * @param city 本次档案整包写入的目标城市
 * @param district 待保存的行政区引用，所属城市须与本次档案写入目标一致
 * @param profile 本次提交审核的完整公开资料，包括花名、介绍及获准展示的属性
 * @param offers 档案的报价档位，各档按原币种保留整数金额
 * @param contacts 档案获准展示的联系入口，包括当前停用的渠道
 * @param publicMedia 属于公开图库的媒体集合，可用于卡片封面及详情轮播
 * @param tagIds 为档案登记的标签字典标识集合
 */
public record ListingRevision(
        CityCode city,
        DistrictId district,
        ListingProfile profile,
        Set<ListingOffer> offers,
        Set<ListingContact> contacts,
        Set<ListingMedia> publicMedia,
        Set<UUID> tagIds) {
}
