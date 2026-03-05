package com.xiaoce.zhiguang.user.domain.dto;

import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * ProfilePatchRequest
 * <p>
 *  用户资料模块的dto
 * 作用是在 前端（App/网页） 和 后端 之间传递用户想要修改的个人资料数据。
 *
 * @author 小策
 * @date 2026/1/20 16:36
 */
public record ProfilePatchRequest(
        @Size(min = 1, max = 64, message = "昵称长度需在 1-64 之间") String nickname,

        @Size(max = 512, message = "个人描述长度不能超过 512") String bio,

        @Pattern(regexp = "(?i)MALE|FEMALE|OTHER|UNKNOWN", message = "性别取值为 MALE/FEMALE/OTHER/UNKNOWN") String gender,

        @PastOrPresent(message = "生日不能晚于今天") LocalDate birthday,

        @Pattern(regexp = "^[a-zA-Z0-9_]{4,32}$", message = "知光号仅支持字母、数字、下划线，长度 4-32") String zgId,

        @Size(max = 128, message = "学校名称长度不能超过 128") String school,

        String tagJson
) {
}
