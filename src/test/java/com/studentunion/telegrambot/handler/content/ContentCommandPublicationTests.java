package com.studentunion.telegrambot.handler.content;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.studentunion.content.api.ContentItemBrief;
import com.studentunion.telegrambot.client.InlineKeyboardButton;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("公告和娱乐文章的后台链接与快捷操作")
class ContentCommandPublicationTests extends ContentCommandFixture {

    @ParameterizedTest
    @CsvSource({"DRAFT, false, 发布", "PUBLISHED, false, 下架", "UNPUBLISHED, false, 置顶", "PUBLISHED, true, 取消置顶"})
    @DisplayName("公告操作使用原始城市和版本，详情链接保留部署子目录")
    void operatesAnnouncement(String status, boolean pinned, String label) {
        var item = new ContentItemBrief(ID, "cd", "站点公告", null, status, pinned, null, 8);
        when(content.listAnnouncements(CD, FIRST)).thenReturn(page(item));
        when(content.publishAnnouncement(ID, "cd", 8)).thenReturn(SAVED);
        when(content.unpublishAnnouncement(ID, "cd", 8)).thenReturn(SAVED);
        when(content.pinAnnouncement(ID, "cd", 8, !pinned)).thenReturn(SAVED);

        command("/announcements cd");
        assertControls("announcements", label);
        click("1 " + label);

        switch (label) {
            case "发布" -> verify(content).publishAnnouncement(ID, "cd", 8);
            case "下架" -> verify(content).unpublishAnnouncement(ID, "cd", 8);
            default -> verify(content).pinAnnouncement(ID, "cd", 8, !pinned);
        }
    }

    @ParameterizedTest
    @CsvSource({"UNPUBLISHED, false, 发布", "PUBLISHED, true, 下架", "DRAFT, false, 精选", "PUBLISHED, true, 取消精选"})
    @DisplayName("娱乐文章按标识切换精选，发布下架额外传入城市")
    void operatesEntertainment(String status, boolean featured, String label) {
        var item = new ContentItemBrief(ID, "cd", "周末指南", null, status, null, featured, 8);
        when(content.listEntertainments(CD, FIRST)).thenReturn(page(item));
        when(content.publishEntertainment(ID, "cd", 8)).thenReturn(SAVED);
        when(content.unpublishEntertainment(ID, "cd", 8)).thenReturn(SAVED);
        when(content.featureEntertainment(ID, 8, !featured)).thenReturn(SAVED);

        command("/entertainments cd");
        assertControls("entertainments", label);
        click("1 " + label);

        switch (label) {
            case "发布" -> verify(content).publishEntertainment(ID, "cd", 8);
            case "下架" -> verify(content).unpublishEntertainment(ID, "cd", 8);
            default -> verify(content).featureEntertainment(ID, 8, !featured);
        }
    }

    private void assertControls(String resource, String label) {
        assertThat(buttons()).contains(new InlineKeyboardButton("1 Web 后台", null,
                "https://console.example.org/app/admin/content/" + resource + "/" + ID));
        assertThat(action("1 " + label).expectedVersion()).isEqualTo(8L);
    }
}
