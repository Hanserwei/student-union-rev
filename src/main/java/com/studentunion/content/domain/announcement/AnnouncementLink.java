package com.studentunion.content.domain.announcement;

import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.content.domain.EditorialText;
import com.studentunion.shared.domain.ExternalUrl;

/**
 * Announcement 聚合的有序站外导航，标签与地址成对保存。
 *
 * @param label 读者看到的站外导航文字
 * @param url 该导航指向的 HTTPS 地址
 */
@Table("announcement_link")
public record AnnouncementLink(String label, String url) {
    /** 拒绝空白标签或无法安全导航的地址。 */
    public AnnouncementLink {
        label = EditorialText.required(label);
        url = new ExternalUrl(url).value();
    }
}
