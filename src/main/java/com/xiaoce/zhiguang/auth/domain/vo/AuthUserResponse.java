package com.xiaoce.zhiguang.auth.domain.vo;

import java.time.LocalDate;

/**
 * 认证用户响应。
 * <p>
 * 面向客户端展示的基础用户信息，供“我是谁”与首页显示使用。
 */
public record AuthUserResponse(
        Long id,           // 用户唯一标识ID
        String nickname,   // 用户昵称
        String avatar,     // 用户头像URL
        String phone,      // 用户手机号码
        String zhId,       // 用户智慧ID
        LocalDate birthday, // 用户生日
        String school,     // 用户所在学校
        String bio,        // 用户个人简介
        String gender,     // 用户性别
        String tagJson     // 用户标签的JSON格式字符串
) {
}