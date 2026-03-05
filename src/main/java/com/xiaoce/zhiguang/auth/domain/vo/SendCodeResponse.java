package com.xiaoce.zhiguang.auth.domain.vo;

import com.xiaoce.zhiguang.common.enums.VerificationScene;

/**
 * 发送验证码请求对象
 * <p>
 * 用于请求发送短信或邮件验证码。
 *
 * @param identifier 接收验证码的手机号或邮箱地址
 * @param scene      业务场景（如：login, register），对应 VerificationScene 枚举
 * @param expireSeconds 验证码过期时间（秒）
 * @author 小策
 */
public record SendCodeResponse(
        String identifier,       // 定义一个String类型的字段identifier，用于接收验证码的手机号或邮箱地址
        VerificationScene scene, // 定义一个VerificationScene类型的字段scene，用于表示业务场景
        int expireSeconds        // 定义一个int类型的字段expireSeconds，用于表示验证码过期时间（秒）

) {}