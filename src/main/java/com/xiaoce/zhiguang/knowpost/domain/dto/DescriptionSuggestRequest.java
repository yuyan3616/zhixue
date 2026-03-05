package com.xiaoce.zhiguang.knowpost.domain.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * DescriptionSuggestRequest
 * <p>
 * 知文 AI 摘要请求
 *
 * @author 小策
 * @date 2026/2/6 15:03
 */
public record DescriptionSuggestRequest(
        @NotBlank(message = "content 不能为空") String content
) {
}
