package com.xiaoce.zhiguang.auth.domain.dto;


import com.xiaoce.zhiguang.common.enums.IdentifierType;
import com.xiaoce.zhiguang.common.enums.VerificationScene;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 发送验证码请求对象
 * <p>
 * 用于请求发送短信或邮件验证码。
 *
 * @param identifierType       账号类型（手机/邮箱），用于区分发送渠道
 * @param identifier 接收验证码的手机号或邮箱地址
 * @param scene      业务场景（如：login-登录, register-注册, reset-重置密码）
 * @author 小策
 */
public record SendCodeRequest(
    @NotNull(message = "账号类型不能为空")
    IdentifierType identifierType,

    @NotBlank(message = "手机号或邮箱不能为空")
    String identifier,

    @NotNull(message = "业务场景不能为空")
    VerificationScene scene
) {}