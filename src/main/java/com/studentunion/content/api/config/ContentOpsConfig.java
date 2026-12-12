package com.studentunion.content.api.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.studentunion.content.api.ContentOpsPort;
import com.studentunion.content.application.admin.AnnouncementEditor;
import com.studentunion.content.application.admin.ContentOpsAdapter;
import com.studentunion.content.application.admin.EntertainmentEditor;
import com.studentunion.content.application.admin.NoticeEditor;
import com.studentunion.content.application.admin.NoticeScope;
import com.studentunion.content.infrastructure.admin.AdminAnnouncementReader;
import com.studentunion.content.infrastructure.admin.AdminBulletinReader;
import com.studentunion.content.infrastructure.admin.AdminEntertainmentReader;
import com.studentunion.content.infrastructure.admin.ContentStatsReader;

/** 仅在装配时绑定后台读模型的可选筛选项，保留各 Reader 自身的只读事务代理。 */
@Configuration(proxyBeanMethods = false)
class ContentOpsConfig {
    // AdminBulletinReader 已依赖应用包的 NoticeScope，在此绑定查询可避免应用包反向依赖基础设施包。
    @Bean
    ContentOpsPort contentOpsPort(ContentStatsReader stats, AdminBulletinReader bulletins,
            AdminAnnouncementReader announcements, AdminEntertainmentReader entertainments,
            NoticeEditor noticeEditor, AnnouncementEditor announcementEditor, EntertainmentEditor entertainmentEditor) {
        return new ContentOpsAdapter(
                stats::stats,
                (city, page) -> bulletins.notices(NoticeScope.ALL, city, null, null, page),
                (city, page) -> announcements.list(city, null, null, null, null, page),
                (city, page) -> entertainments.list(city, null, null, null, null, page),
                noticeEditor, announcementEditor, entertainmentEditor);
    }
}
