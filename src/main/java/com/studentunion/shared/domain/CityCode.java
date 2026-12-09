package com.studentunion.shared.domain;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 地区路由使用的强类型代码，仅允许 1 至 16 个小写 ASCII 字母或数字。
 * 代码格式合法并不代表主体有权访问对应地区。
 *
 * @param value 标识路由或数据归属的城市代码，限 1–16 个小写 ASCII 字母或数字
 */
public record CityCode(String value) {

    /** Web 表单与领域构造共用的城市代码格式。 */
    public static final String REGEX = "[a-z0-9]{1,16}";
    private static final Pattern FORMAT = Pattern.compile(REGEX);

    /**
     * 在构造时确保路由、领域及数据库使用相同的代码格式。
     *
     * @throws NullPointerException 城市代码为空
     * @throws IllegalArgumentException 城市代码不符合格式约束
     */
    public CityCode {
        Objects.requireNonNull(value, "City code must not be null");
        if (!FORMAT.matcher(value).matches()) {
            throw new IllegalArgumentException("A city code must contain 1 to 16 lowercase ASCII letters or digits");
        }
    }
}
