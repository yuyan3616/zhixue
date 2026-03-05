package com.xiaoce.zhiguang.auth.domain.vo;

import java.time.Instant;

/**
 * 令牌响应视图
 * <p>
 * 包含双令牌（Access/Refresh）及其各自的过期时间。
 * 这是一个Java Record类型，用于封装令牌相关的响应数据。
 * @param accessToken      访问令牌（Bearer Token）
 * @param accessExpiresAt  访问令牌过期时间
 * @param refreshToken     刷新令牌
 * @param refreshExpiresAt 刷新令牌过期时间
 * @author 小策
 */
public record TokenResponse(
    String accessToken,    // 访问令牌，用于API请求的身份验证
    Instant accessExpiresAt, // 访问令牌的过期时间
    String refreshToken,  // 刷新令牌，用于获取新的访问令牌
    Instant refreshExpiresAt // 刷新令牌的过期时间
) {}