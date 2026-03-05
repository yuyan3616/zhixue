package com.xiaoce.zhiguang.auth.service;

/**
 * @author 小策
 * @date 2026/1/14
 * @description 有关发送验证码的接口
 */
public interface IVerificationCodeSend {
    void sendCode(String scene, String identifier,String code , int expireMinutes);
}
