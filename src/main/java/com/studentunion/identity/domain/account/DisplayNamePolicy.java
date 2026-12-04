package com.studentunion.identity.domain.account;

import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;

/** 可重复的会员公开昵称。按 Unicode 码点计长，保留多语言文字、组合音标与 emoji 连写。 */
public final class DisplayNamePolicy {
    /** 分隔空格可存在于昵称内部；首尾空格由调用方规范化，控制符和孤立代理项均不能入库。 */
    public static final String FORMAT = "^(?=.*[\\p{L}\\p{N}\\p{P}\\p{S}])"
            + "(?:[\\u200C\\u200D]|[^\\p{Cc}\\p{Cf}\\p{Cs}\\p{Zl}\\p{Zp}]){1,32}$";
    /** 写请求校验和 RFC 9457 字段错误共用的提示。 */
    public static final String MESSAGE = "昵称须为 1 至 32 个字符，至少含一个可见文字、数字、标点或符号，且不能含换行或控制字符";
    private static final Pattern VALID = Pattern.compile(FORMAT);

    private DisplayNamePolicy() {}

    /** 清理首尾的 Unicode 空格（包括全角空格），保留换行等待后续字段校验拒绝。 */
    public static String trimSpaces(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && Character.getType(value.codePointAt(start)) == Character.SPACE_SEPARATOR) {
            start += Character.charCount(value.codePointAt(start));
        }
        while (start < end && Character.getType(value.codePointBefore(end)) == Character.SPACE_SEPARATOR) {
            end -= Character.charCount(value.codePointBefore(end));
        }
        return value.substring(start, end);
    }

    /** @throws BusinessException 规范化后的昵称为空、过长、不可见或包含非法字符 */
    public static String requireValid(@Nullable String value) {
        String name = value == null ? "" : trimSpaces(value);
        if (!VALID.matcher(name).matches()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, MESSAGE);
        }
        return name;
    }
}
