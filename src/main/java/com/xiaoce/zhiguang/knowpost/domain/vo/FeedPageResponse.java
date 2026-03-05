package com.xiaoce.zhiguang.knowpost.domain.vo;

import java.util.List;

/**
 * FeedPageResponse
 * <p>
 *  首页 Feed 分页响应。
 *
 * @author 小策
 * @date 2026/1/22 19:06
 */
public record FeedPageResponse(
        List<FeedItemResponse> items,
        int page,
        int size,
        boolean hasMore
) {
}
