package com.xiaoce.zhiguang.knowpost.domain.vo;

/**
 * KnowPostDraftCreateResponse
 * <p>
 *  创建草稿响应：返回新建的帖子 ID（字符串避免前端精度丢失）。
 *
 * @author 小策
 * @date 2026/2/6 15:09
 */
public record KnowPostDraftCreateResponse(
        String id
) {
}
