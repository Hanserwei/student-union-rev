package com.studentunion.telegrambot.handler.catalog;

import com.studentunion.telegrambot.state.BotCallbackAction;

/** 供通用菜单复用的车库指令说明与只读快捷入口。按钮点击时仍由车库处理器重新检查管理员角色。 */
public final class CatalogMenu {
    /** 关键词可匹配编号或花名。 */
    public static final String LISTING_ARGUMENTS = "<编号或关键词>";
    /** 快捷修改必须提供城市与精确编号。 */
    public static final String AVAIL_ARGUMENTS = "<cityCode> <displayCode> <open|resting|unknown>";
    /** 省略城市时浏览全站专区。 */
    public static final String COLLECTIONS_ARGUMENTS = "[cityCode]";

    static final String LISTING_USAGE = "/listing " + LISTING_ARGUMENTS;
    static final String AVAIL_USAGE = "/avail " + AVAIL_ARGUMENTS;
    static final String COLLECTIONS_USAGE = "/collections " + COLLECTIONS_ARGUMENTS;

    private CatalogMenu() {}

    /** 返回全站专区首页的服务端动作，调用方须为当前操作者签发一次性按钮。 */
    public static BotCallbackAction collections() {
        return new CollectionPage(null, 0).open();
    }
}
