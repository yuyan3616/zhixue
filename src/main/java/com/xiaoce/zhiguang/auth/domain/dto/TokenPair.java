package com.xiaoce.zhiguang.auth.domain.dto;

import java.time.Instant;
/**
 * 访问令牌与刷新令牌的组合。
 * <p>
 * 用于封装登录成功或刷新 Token 后返回给前端的完整令牌信息。
 */
public record TokenPair(
        /** 访问令牌 (JWT 字符串，Bearer 使用) */
        String accessToken,

        /** 访问令牌过期时间 Instant 是 Java 8 引入的 “时间线上的一个瞬时点”。*/
        Instant accessTokenExpiresAt,

        /** 刷新令牌 (JWT 字符串，仅用于刷新接口) */
        String refreshToken,

        /** 刷新令牌过期时间 */
        Instant refreshTokenExpiresAt,

        /** 刷新令牌 ID (jti，用于白名单存储与撤销) */
        String refreshTokenId

) {
}
