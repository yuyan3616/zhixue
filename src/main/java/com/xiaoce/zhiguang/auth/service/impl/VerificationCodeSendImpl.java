package com.xiaoce.zhiguang.auth.service.impl;

import com.xiaoce.zhiguang.auth.service.IVerificationCodeSend;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * @author 小策
 * @date 2026/1/14
 * @description 实现验证码发送的业务类
 */
@Component
@Slf4j
public class VerificationCodeSendImpl implements IVerificationCodeSend {

/**
 * 发送验证码的方法,不实际发送，测试
 * @param scene 场景标识，用于区分不同的验证码使用场景
 * @param identifier 接收验证码的标识，如手机号、邮箱等
 * @param code 需要发送的验证码内容
 * @param expireMinutes 验证码的有效期（分钟）
 */
    @Override
    public void sendCode(String scene, String identifier, String code, int expireMinutes) {
    // 记录发送验证码的相关信息日志
       log.info("发送的验证码相关信息: scene:{}\n\tidentifier:{}\n\tcode:{}\n\texpireMinutes:{}\n\t",scene,identifier,code,expireMinutes);
    }
}
