package com.studentunion.catalog.application.admin.listing;

import java.util.Set;
import java.util.UUID;

import com.studentunion.catalog.domain.listing.DistrictId;
import com.studentunion.catalog.domain.profile.ListingContact;
import com.studentunion.catalog.domain.profile.ListingMedia;
import com.studentunion.catalog.domain.profile.ListingOffer;
import com.studentunion.catalog.domain.profile.ListingProfile;
import com.studentunion.shared.domain.CityCode;

/** 一次提交覆盖的全套公开资料，私有实拍通过独立的受控文件用例写入。 */
public record ListingRevision(CityCode city, DistrictId district, ListingProfile profile, Set<ListingOffer> offers,
        Set<ListingContact> contacts, Set<ListingMedia> publicMedia, Set<UUID> tagIds) {
}
