package com.xiaoce.zhiguang.common.utils;

/**
 * <p>
 * redis相关工具类
 * <p>
 *
 * @author 小策
 * @date 2026/1/15
 * @description
 */
public class RedisUtils {
    public RedisUtils() {
    }

/**
 * 构建验证码在Redis中存储的键
 * @param scene 场景标识，用于区分不同类型的验证码
 * @param identifier 唯一标识，通常是手机号或邮箱等
 * @return 返回格式为"场景前缀:场景:标识"的字符串，作为Redis中的键
 */
    public static String buildVerificationKey(String prefix,String scene, String identifier , String data){
    // 使用字符串格式化方法，将验证码前缀、场景和标识符拼接成完整的键
        String baseKey =  "%s%s:%s".formatted(prefix, scene, identifier);
        // 2. 判断 data 是否有值（既不是 null，也不是空字符串）
        if (data != null && !data.isEmpty()) {
            // 如果有值，就在后面补上 ":data"
            return baseKey + ":" + data;
        }

        // 3. 如果没值，直接返回基础部分
        return baseKey;
    }

    public static String buildTokenKey(String prefix,Long userId, String tokenId){
        return "%s%d:%s".formatted(prefix, userId, tokenId);
    }


}
