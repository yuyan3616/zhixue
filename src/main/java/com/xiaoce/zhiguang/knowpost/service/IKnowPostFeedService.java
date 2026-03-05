package com.xiaoce.zhiguang.knowpost.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.xiaoce.zhiguang.knowpost.domain.po.KnowPosts;
import com.xiaoce.zhiguang.knowpost.domain.vo.FeedPageResponse;

/**
 * IKnowPostFeedService
 * <p>
 * 该接口定义了获取动态信息的相关服务方法
 * 主要用于获取公开动态和用户发布的动态信息
 *
 * @author 小策
 * @date 2026/2/7 10:08
 */
public interface IKnowPostFeedService extends IService<KnowPosts> {
    /**
     * 获取公开动态信息
     *
     * @param page 当前页码
     * @param size 每页大小
     * @param currentUserIdNullable 当前登录用户的ID（可为null）
     * @return 返回分页的动态信息响应对象
     */
    FeedPageResponse getPublicFeed(int page, int size, Long currentUserIdNullable);

    /**
     * 获取指定用户发布的动态信息
     *
     * @param userId 用户ID
     * @param page 当前页码
     * @param size 每页大小
     * @return 返回分页的动态信息响应对象
     */
    FeedPageResponse getMyPublished(long userId, int page, int size);
}
