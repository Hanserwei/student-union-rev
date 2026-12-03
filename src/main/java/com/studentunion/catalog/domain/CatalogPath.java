package com.studentunion.catalog.domain;

import java.util.Objects;
import java.util.Set;

/** 公开路径保留历史编号的字符与大小写，包括加号和组合字符；整段须能由代理与 Servlet 一致解析。 */
public final class CatalogPath {

    private static final String DELIMITERS = "/\\;?#%";
    private static final Set<String> LISTING_ROUTES = Set.of("filters", "suggest", "search");

    private CatalogPath() {
    }

    /**
     * 校验单段路径。旧号与专区位于不同父路由，可使用车库固定端点的名字。
     * @throws IllegalArgumentException 路径包含分隔符、空白、点段或需要额外解释的符号
     */
    public static String segment(String value) {
        Objects.requireNonNull(value, "路径段");
        if (value.isEmpty() || value.equals(".") || value.equals("..")
                || value.codePoints().anyMatch(CatalogPath::ambiguousCharacter)) {
            throw new IllegalArgumentException("编号或专区路径含有空白、控制字符或歧义分隔符");
        }
        return value;
    }

    private static boolean ambiguousCharacter(int codePoint) {
        // 百分号可能引发二次解码；分号会启动 MVC 矩阵参数，问号和井号会被客户端当成查询与片段。
        return DELIMITERS.indexOf(codePoint) >= 0 || Character.isISOControl(codePoint)
                || Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
    }

    /**
     * 当前展示编号占用车库根路径的一级子路由，必须避开实际的固定端点。
     * @throws IllegalArgumentException 路径段无效或与车库固定路由同名
     */
    public static String displayCode(String value) {
        segment(value);
        if (LISTING_ROUTES.contains(value)) {
            throw new IllegalArgumentException("展示编号与车库固定路由重名");
        }
        return value;
    }
}
