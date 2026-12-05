package com.studentunion.shared.domain;

import java.util.Locale;

/** 公开素材写入时的运营用途。目录只从枚举派生，上传方无法指定任意路径。 */
public enum PublicMediaUsage {
    /** 档案的公开轮播图或视频。 */
    LISTING_PUBLIC,
    /** CMS 稿件的公开封面或配图。 */
    CONTENT_COVER,
    /** 专区入口的公开封面。 */
    COLLECTION_COVER,
    /** 运营活动的公开封面。 */
    ACTIVITY_COVER,
    /** 竞拍场次的公开封面。 */
    AUCTION_COVER;

    /** 返回对象键的首段。该段随已发布的本站媒体地址长期保留。 */
    public String directory() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
