package com.xiaoce.zhiguang.auth.domain.vo;

/**
 * 认证综合响应视图
 * <p>
 * 登录注册成功后返回的组合对象。
 * <p>
 * 聚合了令牌信息和当前用户的基础信息，减少前端请求次数。
 *
 * @param token 生成的令牌对
 * @param user  当前登录用户的信息
 * @author 小策
 */
// 使用Java record关键字创建一个不可变的数据类
public record AuthResponse(
    // TokenResponse类型的字段，用于存储生成的令牌对信息
    TokenResponse token,
    // AuthUserResponse类型的字段，用于存储当前登录用户的信息
    AuthUserResponse user
) {}