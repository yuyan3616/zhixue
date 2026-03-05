package com.xiaoce.zhiguang.knowpost.domain.dto;

import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * KnowPostPatchRequest
 * <p>
 * 帖子元数据更新请求（部分字段可选）。
 *
 * @author 小策
 * @date 2026/2/6 15:09
 */
public record KnowPostPatchRequest(
        String title,
        Long tagId,
        @Size(max = 20) List<String> tags,
        @Size(max = 20) List<String> imgUrls,
        String visible,
        Boolean isTop,
        String description
) {
}
