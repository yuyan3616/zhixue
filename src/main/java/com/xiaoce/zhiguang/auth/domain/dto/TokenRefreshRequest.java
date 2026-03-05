package com.xiaoce.zhiguang.auth.domain.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 刷新令牌请求对象
 * <p>
 * 当 AccessToken 过期时，使用 RefreshToken 换取新的令牌对。
 * <p>
 * 只需要携带 RefreshToken 即可，无需其他参数。
 *
 * @param refreshToken 持有的刷新令牌
 * @author 小策
 */
public record TokenRefreshRequest(
    @NotBlank(message = "刷新令牌不能为空")
    String refreshToken
) {}