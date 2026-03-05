package com.xiaoce.zhiguang.knowpost.domain.vo;

import java.util.List;

/**
 * FeedItemResponse
 * <p>
 * 首页 Feed 单条记录
 *
 * @author 小策
 * @date 2026/1/22 19:06
 */
public record FeedItemResponse(
        String id,
        String title,
        String description,
        String coverImage,
        List<String> tags,
        String authorAvatar,
        String authorNickname,
        String tagJson,
        Long likeCount,
        Long favoriteCount,
        Boolean liked,
        Boolean faved,
        Boolean isTop
) {
}
