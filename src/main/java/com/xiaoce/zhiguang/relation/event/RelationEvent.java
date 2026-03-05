package com.xiaoce.zhiguang.relation.event;

/**
 * RelationEvent
 * <p>
 * 使用 Java Record 类型定义，适用于 Canal 监听 binlog 后解析出来的不可变数据载荷。
 *主要用于描述用户之间的社交关系变动（如关注、取消关注、屏蔽等）。
 *
 * @param type   事件的具体动作类型。
 * 例如："FOLLOWER_ADDED"   - 新增关注"FOLLOWER_REMOVED" - 取消关注"FRIEND_ADDED"     - 互粉成好友
 * @param fromUserId 动作的发起者用户 ID（例如：点击“关注”按钮的人）。
 * @param toUserId   动作的接收者用户 ID（例如：被关注的人）。
 * @param id         对应数据库业务表（如 user_follower 表）的主键 ID。
 * 在异步处理或追溯日志时，用于关联底层持久化记录。
 * @author 小策
 * @date 2026/1/31 14:12
 */
public record RelationEvent(
        String type,
        Long fromUserId,
        Long toUserId,
        Long id
) {
}
