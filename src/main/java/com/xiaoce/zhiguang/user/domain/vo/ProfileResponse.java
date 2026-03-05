package com.xiaoce.zhiguang.user.domain.vo;

import com.xiaoce.zhiguang.user.domain.po.Users;

import java.time.LocalDate;

/**
 * ProfileResponse
 * <p>
 * 用户资料响应对象 (VO)
 * 作用：后端将数据库中的用户信息脱敏、整理后，返回给前端展示。
 * 它是用户在“个人中心”或“他人主页”看到的资料视图。
 *
 * @author 小策
 * @date 2026/1/20 16:37
 */
public record ProfileResponse(
        /**
         * 用户唯一标识 ID
         */
        Long id,

        /**
         * 用户昵称
         */
        String nickname,

        /**
         * 头像 URL 地址 (通常是 OSS 访问链接)
         */
        String avatar,

        /**
         * 个人简介/签名
         */
        String bio,

        /**
         * 知光号 (用户自定义的唯一标识 ID)
         */
        String zgId,

        /**
         * 性别 (如：MALE, FEMALE, OTHER, UNKNOWN)
         */
        String gender,

        /**
         * 出生日期
         */
        LocalDate birthday,

        /**
         * 学校/教育背景
         */
        String school,

        /**
         * 绑定手机号 (通常会做掩码处理，如 138****0000)
         */
        String phone,

        /**
         * 绑定邮箱
         */
        String email,

        /**
         * 用户标签 (JSON 格式字符串)
         */
        String tagJson
) {
    /**
     * 静态工厂方法：将数据库 PO 对象安全地转换为展示用的 VO 对象
     * @param user 数据库 Users 实体
     * @return 转换后的 ProfileResponse
     */
    public static ProfileResponse fromEntity(Users user) {
        if (user == null) return null;
        return new ProfileResponse(
                user.getId(),
                user.getNickname(),
                // 如果头像为空，这里可以处理默认值
                user.getAvatar() == null ?"https://xiaoce-zhiguang.oss-cn-shenzhen.aliyuncs.com/default.jpg"  : user.getAvatar(),
                user.getBio(),
                user.getZgId(),
                user.getGender(),
                user.getBirthday(),
                user.getSchool(),
                // 在此处进行手机号脱敏处理
                maskPhone(user.getPhone()),
                maskEmail(user.getEmail()),
                user.getTagsJson()
        );
    }
    private static String maskPhone(String phone) {
        if (phone == null || phone.length() < 11) return phone;
        return phone.replaceAll("(\\d{3})\\d{4}(\\d{4})", "$1****$2");
    }

    private static String maskEmail(String email) {
        if (email == null || !email.contains("@")) return email;
        return email.replaceAll("(\\w).*(?=@)", "$1****");
    }
}
