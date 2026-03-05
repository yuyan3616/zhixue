package com.xiaoce.zhiguang.auth.domain.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 登出请求参数 DTO
 * <p>
 * 只需要接收刷新令牌，用于在服务端将其失效（移除白名单）。
 * </p>
 * @param refreshToken 需要吊销的刷新令牌
 */
public record LogoutRequest(
    @NotBlank(message = "刷新令牌不能为空")
    String refreshToken
) {

}