package com.xiaoce.zhiguang.search.domain.vo;

import java.util.List;

/**
 * SuggestResponse
 * <p>
 * 联想响应：返回候选标题列表。
 *
 * @author 小策
 * @date 2026/2/14 17:31
 */
public record SuggestResponse(
        List<String> items
) {
}
