package com.xiaoce.zhiguang.knowpost.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * KnowPostContentConfirmRequest
 * <p>
 * 内容上传确认请求。
 *
 * @author 小策
 * @date 2026/2/6 15:05
 */
public record KnowPostContentConfirmRequest(
        @NotBlank String objectKey,
        @NotBlank String etag,
        @NotNull Long size,
        @NotBlank String sha256
) {
}
