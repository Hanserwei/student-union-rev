package com.studentunion.content.api;

/** 发送前由内容模块核验公开资格，投递方无需读取草稿或访问管理端口。 */
public interface AnnouncementBroadcastLookup {
    /** 仅当前生效的原发布批次可公开，同一稿件重新预约后旧事件失效。 */
    boolean isVisible(AnnouncementPublication publication);
}
