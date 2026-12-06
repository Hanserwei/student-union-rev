package com.studentunion.identity;

/** 供管理端资格台账与日榜按会员名称检索的只读关系契约，包含已停用的历史账号。 */
public final class AdminMemberDirectory {
    /**
     * 每个会员一行，列为 user_id、username、display_name、active_telegram_member。
     * 实时日榜以最后一列筛选有效且已绑定的会员。真实用户名仅用于管理端投影。
     */
    public static final String VIEW = "identity_admin_member_directory";

    private AdminMemberDirectory() {}
}
