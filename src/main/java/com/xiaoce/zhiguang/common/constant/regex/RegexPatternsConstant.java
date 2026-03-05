package com.xiaoce.zhiguang.common.constant.regex;

import java.util.regex.Pattern;

public class RegexPatternsConstant {
    
    // 私有构造，防止被 new
    private RegexPatternsConstant() {}

    /**
     * 手机号正则 (简单的 1 开头 11 位数字)
     */
    public static final String PHONE_REGEX = "^1\\d{10}$";
    public static final Pattern PHONE_PATTERN = Pattern.compile(PHONE_REGEX);

    /**
     * 邮箱正则
     */
    public static final String EMAIL_REGEX = "^[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}$";
    // 加上 CASE_INSENSITIVE 忽略大小写
    public static final Pattern EMAIL_PATTERN = Pattern.compile(EMAIL_REGEX, Pattern.CASE_INSENSITIVE);
}