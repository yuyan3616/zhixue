package com.xiaoce.zhiguang.relation.service;

import com.xiaoce.zhiguang.user.domain.vo.ProfileResponse;

import java.util.List;
import java.util.Map;

/**
 * IRelationService
 * <p>
 * 该接口负责维护用户间的社交拓扑关系。为了应对高并发和大数据量，
 * 提供了基于传统 Offset 的分页和基于时间戳 Cursor 的高性能分页。
 *
 * @author 小策
 * @date 2026/1/31 14:28
 */
public interface IRelationService {
    /**
     * 【核心写入】关注操作
     * <p>实现逻辑建议：在事务内插入关系记录并同时写入 Outbox 表，以便 Canal 同步</p>
     * @param fromUserId 发起关注的用户ID (A)
     * @param toUserId   被关注的用户ID (B)
     * @return true: 关注成功; false: 已关注或操作失败
     */
    boolean follow(long fromUserId, long toUserId);

    /**
     * 【核心写入】取消关注
     * @param fromUserId 发起取消的用户ID
     * @param toUserId   被取消的用户ID
     * @return true: 取消成功; false: 未关注或操作失败
     */
    boolean unfollow(long fromUserId, long toUserId);

    /**
     * 【状态查询】单向关注判断
     * @return true: A 关注了 B
     */
    boolean isFollowing(long fromUserId, long toUserId);

    /**
     * 【列表查询】关注列表 (偏移量分页)
     * <p>适用于数据量较小或后台管理系统</p>
     * @param offset 跳过的记录数
     * @return 关注的用户 ID 列表
     */
    List<Long> following(long userId, int limit, int offset);

    /**
     * 【列表查询】粉丝列表 (偏移量分页)
     */
    List<Long> followers(long userId, int limit, int offset);

    /**
     * 【状态查询】关系三态分析
     * 返回 Map 包含：
     * 1. following: 我是否关注了他
     * 2. followedBy: 他是否关注了我
     * 3. mutual: 是否互粉
     * </p>
     */
    Map<String, Boolean> relationStatus(long userId, long otherUserId);

    /**
     * 【高性能查询】关注列表 (游标分页)
     * <p>采用时间戳作为游标，避免深分页性能问题，适用于移动端无限下拉
     * @param cursor 上一页最后一条记录的时间戳（毫秒）
     */
    List<Long> followingCursor(long userId, int limit, Long cursor);

    /**
     * 【高性能查询】粉丝列表 (游标分页)
     */
    List<Long> followersCursor(long userId, int limit, Long cursor);

    /**
     * 【视图聚合】关注列表资料版
     * 逻辑：先查 ID 列表，再批量调用 Profile 接口填充头像、昵称等资料
     */
    List<ProfileResponse> followingProfiles(long userId, int limit, int offset, Long cursor);


    /**
     * 【视图聚合】粉丝列表资料版
     */
    List<ProfileResponse> followersProfiles(long userId, int limit, int offset, Long cursor);

    Map<String, Long> counter(long userId);
}
