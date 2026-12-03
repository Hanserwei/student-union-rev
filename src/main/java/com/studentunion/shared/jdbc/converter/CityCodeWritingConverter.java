package com.studentunion.shared.jdbc.converter;

import org.springframework.core.convert.converter.Converter;
import org.springframework.data.convert.WritingConverter;

import com.studentunion.shared.domain.CityCode;

/**
 * 将已校验的城市代码写为 JDBC 字符串，保持领域表示与数据库表示的一致性。
 */
@WritingConverter
public final class CityCodeWritingConverter implements Converter<CityCode, String> {

    /**
     * 返回城市代码的原始合法字符串，供 JDBC 参数绑定使用。
     *
     * @param source 非空的城市代码值对象
     * @return 对应的数据库字符串
     */
    @Override
    public String convert(CityCode source) {
        return source.value();
    }
}
