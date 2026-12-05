package com.studentunion.content.application.view;

import com.studentunion.shared.domain.ExternalUrl;

/**
 * 经过协议校验的公开站外导航。
 *
 * @param label 读者看到的站外导航文字
 * @param url 该导航指向的 HTTPS 地址
 */
public record LinkView(String label, String url) {
    /** 从数据库读取导航目标时再次验证协议与主机。 */
    public LinkView {
        url = new ExternalUrl(url).value();
    }
}
