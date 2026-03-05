package com.xiaoce.zhiguang.auth.domain.dto;

import com.xiaoce.zhiguang.common.enums.IdentifierType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 登录请求参数 DTO
 * <p>
 * 兼容“密码模式”和“验证码模式”。
 * </p>
 * @param identifierType       账号类型（USERNAME/PHONE/EMAIL），必填
 * @param identifier 账号标识（用户名/手机号/邮箱），必填
 * @param password   密码（当使用密码登录时必填）
 * @param code       验证码（当使用验证码登录时必填）
 */
public record LoginRequest(
    @NotNull(message = "账号类型不能为空")
    IdentifierType identifierType,

    @NotBlank(message = "账号不能为空")
    String identifier,

    String password,

    String code

) {

}