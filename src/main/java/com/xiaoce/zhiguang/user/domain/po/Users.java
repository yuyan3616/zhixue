package com.xiaoce.zhiguang.user.domain.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * <p>
 * 用户核心表
 * </p>
 *
 * @author 小策
 * @since 2026-01-13
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("users")
@Builder
@Schema(description = "用户核心实体对象")
public class Users implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description = "手机号 (唯一)", example = "13800138000")
    private String phone;

    @Schema(description = "邮箱 (唯一)", example = "zhiguang@example.com")
    private String email;

    @Schema(description = "密码哈希 (加密存储，不对外暴露)", hidden = true) // hidden=true 让它在文档里隐藏
    private String passwordHash;

    @Schema(description = "用户昵称", example = "智光小助手")
    private String nickname;

    @Schema(description = "头像URL (OSS地址)", example = "https://oss.zhiguang.com/avatar/1.jpg")
    private String avatar;

    @Schema(description = "个人简介", example = "这里是个人简介...")
    private String bio;

    @Schema(description = "知光号/自定义ID (唯一)", example = "zhiguang_official")
    private String zgId;

    @Schema(description = "性别", example = "MALE")
    private String gender;

    @Schema(description = "出生日期", example = "2000-01-01")
    private LocalDate birthday;

    @Schema(description = "学校/毕业院校", example = "清华大学")
    private String school;

    @Schema(description = "用户标签 (JSON格式)", example = "[\"Java\", \"AI\"]")
    private String tagsJson;

    @Schema(description = "注册时间")
    private LocalDateTime createdAt;

    @Schema(description = "上次更新时间")
    private LocalDateTime updatedAt;
}