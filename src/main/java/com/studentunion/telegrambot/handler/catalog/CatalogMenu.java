package com.studentunion.telegrambot.handler.catalog;

import com.studentunion.telegrambot.state.BotCallbackAction;

/** 供通用菜单复用的车库指令说明与只读快捷入口。按钮点击时仍由车库处理器重新检查管理员角色。 */
public final class CatalogMenu {
    static final String LISTING_USAGE = "/listing <编号或关键词>";
    static final String AVAIL_USAGE = "/avail <cityCode> <displayCode> <open|resting|unknown>";
    static final String COLLECTIONS_USAGE = "/collections [cityCode]";

    private CatalogMenu() {}

    /** 管理员菜单与各命令的参数错误提示共用同一套语法。 */
    public static String help() {
        return String.join("\n", "车库管理",
                LISTING_USAGE + " 查询档案",
                AVAIL_USAGE + " 修改营业状态",
                COLLECTIONS_USAGE + " 查看或上下架专区");
    }

    /** 返回全站专区首页的服务端动作，调用方须为当前操作者签发一次性按钮。 */
    public static BotCallbackAction collections() {
        return new CollectionPage(null, 0).open();
    }
}
