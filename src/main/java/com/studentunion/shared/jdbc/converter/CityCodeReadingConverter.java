package com.studentunion.shared.jdbc.converter;

import org.springframework.core.convert.converter.Converter;
import org.springframework.data.convert.ReadingConverter;

import com.studentunion.shared.domain.CityCode;

/**
 * 将 JDBC 读取的字符串恢复为城市代码，确保已有持久化数据也满足领域格式约束。
 */
@ReadingConverter
public final class CityCodeReadingConverter implements Converter<String, CityCode> {

    /**
     * 将数据库中的城市代码转换为经过校验的领域值对象。
     *
     * @param source 非空的数据库字符串
     * @return 合法的城市代码
     * @throws IllegalArgumentException 已存储的城市代码格式无效
     */
    @Override
    public CityCode convert(String source) {
        return new CityCode(source);
    }
}
