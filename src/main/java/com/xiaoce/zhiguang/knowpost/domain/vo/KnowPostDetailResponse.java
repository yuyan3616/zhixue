package com.xiaoce.zhiguang.knowpost.domain.vo;

import java.time.Instant;
import java.util.List;

/**
 * KnowPostDetailResponse
 * <p>
 * 知文详情响应。
 *
 * @author 小策
 * @date 2026/2/6 15:08
 */
public record KnowPostDetailResponse(
        String id,
        String title,
        String description,
        String contentUrl,
        List<String> images,
        List<String> tags,
        String authorId,
        String authorAvatar,
        String authorNickname,
        String authorTagJson,
        Long likeCount,
        Long favoriteCount,
        Boolean liked,
        Boolean faved,
        Boolean isTop,
        String visible,
        String type,
        Instant publishTime
) {
}
