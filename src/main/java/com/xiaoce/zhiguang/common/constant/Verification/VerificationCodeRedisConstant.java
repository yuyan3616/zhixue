package com.xiaoce.zhiguang.common.constant.Verification;

/**
 * @author 小策
 * @date 2026/1/14
 * @description 验证码相关的常量定义类
 * 该类用于定义验证码功能中使用到的Redis键名和字段名常量
 */
public class VerificationCodeRedisConstant {



    // 验证码字段名常量
    public static final String FIELD_CODE = "code"; // 验证码值在Redis中存储的字段名



    // 最大尝试次数字段名常量
    public static final String FIELD_MAX_ATTEMPTS = "maxAttempts"; // 最大尝试次数在Redis中存储的字段名



    // 当前尝试次数字段名常量
    public static final String FIELD_ATTEMPTS = "attempts"; // 当前尝试次数在Redis中存储的字段名



    // 验证码键前缀常量
    public static final String VERIFICATION_CODE_PREFIX = "auth:code："; // 验证码在Redis中的键前缀



    // 最后一次验证码键前缀常量
    public static final String VERIFICATION_CODE_LAST_PREFIX = "auth:code:last:"; // 最后一次验证码在Redis中的键前缀



    // 验证码每日计数键前缀常量
    public static final String VERIFICATION_CODE_DAY_COUNT = "auth:code:count:"; // 验证码每日计数在Redis中的键前缀
}
