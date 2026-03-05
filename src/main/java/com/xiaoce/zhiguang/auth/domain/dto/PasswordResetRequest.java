package com.xiaoce.zhiguang.auth.domain.dto;

import com.xiaoce.zhiguang.common.enums.IdentifierType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * 重置密码请求对象
 * <p>
 * 用户忘记密码时，通过验证码重置新密码。
 *
 * @param identifier  用户账号（手机号/邮箱）
 * @param identifierType  账号类型（手机/邮箱）
 * @param code        收到的验证码
 * @param newPassword 新密码（建议前端先做一次加密或正则校验）
 * @author 小策
 */
public record PasswordResetRequest(
    @NotBlank(message = "账号不能为空")
    String identifier,

    @NotNull(message = "账号类型不能为空")
    IdentifierType identifierType,

    @NotBlank(message = "验证码不能为空")
    String code,

    @NotBlank(message = "新密码不能为空")
    // 这里可以加正则，例如要求6位以上
    @Pattern(regexp = "^.{6,32}$", message = "密码长度必须在6-32位之间")
    String newPassword
) {}