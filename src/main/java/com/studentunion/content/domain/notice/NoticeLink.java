package com.studentunion.content.domain.notice;

import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.content.domain.EditorialText;
import com.studentunion.shared.domain.ExternalUrl;

/**
 * SiteNotice 聚合的有序站外导航，标签与地址成对保存。
 *
 * @param label 读者看到的站外导航文字
 * @param url 该导航指向的 HTTPS 地址
 */
@Table("site_notice_link")
public record NoticeLink(String label, String url) {
    /** 拒绝空白标签或无法安全导航的地址。 */
    public NoticeLink {
        label = EditorialText.required(label);
        url = new ExternalUrl(url).value();
    }
}
