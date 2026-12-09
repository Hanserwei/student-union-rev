package com.studentunion.catalog.domain.tag;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;

/** 标签字段进入公共字典前排除未成年描述。中文年龄、英文年龄与全角数字先按统一形式比较。 */
final class AdultTagPolicy {
    private static final String AGE = "(?:0?[0-9]|1[0-7])";
    private static final Pattern PROHIBITED = Pattern.compile(
            "未成年|未[滿满]\\s*(?:十八|18)|不[足到]\\s*(?:十八|18)\\s*[岁歲]|十八[岁歲]以下|18\\s*[岁歲]以下|"
            + "(?<![a-z])(?:minors?|underage|under\\s*18|juveniles?|preteen|children|child)(?![a-z])|"
            + "中学生|中學生|初中生|小学生|小學生|幼女|幼童|儿童|兒童|"
            + "(?<![0-9])" + AGE + "\\s*(?:周?[岁歲]|週歲|years?[ -]?old|year[ -]old|y[./]?o\\b)|"
            + "(?:age[d]?\\s*[:=-]?\\s*)" + AGE + "(?![0-9])|"
            + "(?<![零一二两兩三四五六七八九十百])(?:[零一二两兩三四五六七八九]|十[一二三四五六七]?)周?[岁歲]");

    private AdultTagPolicy() {}

    /** @throws BusinessException 字段宣称或暗示未成年，对单条或批量写入均提供可公开的固定原因 */
    static void check(String value) {
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        if (PROHIBITED.matcher(" " + normalized.replace('_', ' ').replace('-', ' ') + " ").find()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "标签不得包含未成年主体或低于十八岁的年龄描述");
        }
    }
}
