package com.xiaoce.zhiguang.counter.domain.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * ActionRequest
 * <p>
 * 行为请求体：用于点赞/收藏等操作的实体标识。
 *
 * @author 小策
 * @date 2026/1/27 12:43
 */
public record ActionRequest(
        @NotBlank(message = "实体类型不能为空")
        String entityType, // 如: knowpost

        @NotBlank(message = "实体ID不能为空")
        String entityId    // 内容ID
) {
}
