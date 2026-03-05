package com.xiaoce.zhiguang.knowpost.domain.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * KnowPostVisibilityPatchRequest
 * <p>
 * TODO: 请在此处简要描述类的功能
 *
 * @author 小策
 * @date 2026/2/6 15:16
 */
public record KnowPostVisibilityPatchRequest(
        @NotBlank String visible
) {
}
