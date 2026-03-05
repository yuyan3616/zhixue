package com.xiaoce.zhiguang.search.domain.vo;

import com.xiaoce.zhiguang.knowpost.domain.vo.FeedItemResponse;

import java.util.List;

/**
 * SearchResponse
 * <p>
 *  搜索响应：包含结果列表与分页游标。
 *  这是一个Java 14+引入的record类型，用于封装搜索响应数据。
 *
 * @author 小策
 * @date 2026/2/14 17:30
 */
public record SearchResponse(
        // 搜索结果列表，包含多个FeedItemResponse对象
        List<FeedItemResponse> items,
        // 分页游标，用于获取下一页数据
        String nextAfter,
        // 是否还有更多结果
        boolean hasMore
) {
}
