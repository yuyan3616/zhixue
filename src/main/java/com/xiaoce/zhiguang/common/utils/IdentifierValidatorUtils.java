package com.xiaoce.zhiguang.common.utils;

import com.xiaoce.zhiguang.common.constant.regex.RegexPatternsConstant;

public  class IdentifierValidatorUtils {

    private IdentifierValidatorUtils() {
    }

    /**
     * 校验手机号格式（中国大陆 11 位，以 1 开头）。
     *
     * @param phone 手机号字符串。
     * @return 是否匹配手机号正则。
     */
    public static boolean isValidPhone(String phone) {
        return phone != null && RegexPatternsConstant.PHONE_PATTERN.matcher(phone).matches();
    }

    /**
     * 校验邮箱格式（大小写不敏感）。
     *
     * @param email 邮箱字符串。
     * @return 是否匹配邮箱正则。
     */
    public static boolean isValidEmail(String email) {
        return email != null && RegexPatternsConstant.EMAIL_PATTERN.matcher(email).matches();
    }
}