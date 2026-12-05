package com.studentunion.identity.web.admin;

/**
 * 本次强制登出实际吊销的活跃设备数。
 *
 * @param revokedSessionCount 本次操作实际吊销的活跃会话数，零表示无需吊销
 */
record RevokedSessions(int revokedSessionCount) {}
