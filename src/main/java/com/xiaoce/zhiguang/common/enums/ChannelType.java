package com.xiaoce.zhiguang.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * ChannelType
 * <p>
 * 登录日志有关的常量类-登录的方式
 *
 * @author 小策
 * @date 2026/1/15 20:23
 */
@Getter
@AllArgsConstructor
public enum ChannelType {
    LOGIN_PASSWORD("LOGIN_PASSWORD", "用户密码登录失败"),
    LOGIN_CODE("LOGIN_CODE", "用户验证码登录失败"),
    LOGIN_SUCCESS("LOGIN_SUCCESS", "用户登录成功"),
    REGISTER("REGISTER", "用户注册"),
    FORGET_PASSWORD("FORGET_PASSWORD", "忘记密码"),
    RESET_PASSWORD("RESET_PASSWORD", "重置密码"),
    // 以后扩展很方便
    UPDATE_PROFILE("UPDATE_PROFILE", "更新资料");

    private final String code;
    private final String description;

}
