package com.xiaoce.zhiguang.counter.event;

import lombok.Data;

/**
 * CounterEvent
 * <p>
 * 核心职责：
 * 定义了生产者（业务系统）和消费者（计数引擎）之间的通信契约。
 * 无论前端发生什么动作（点赞、取消点赞、收藏），都会被封装成这个统一的事件对象，
 * 序列化为 JSON 后投递到 Kafka。
 *
 * @author 小策
 * @date 2026/1/22 15:02
 */
@Data
public class CounterEvent {
    /**
     * 实体类型。
     * 标识是对谁进行操作，例如 "article" (文章), "comment" (评论), "user" (用户)。
     * 配合 CounterKeys.sdsKey() 使用。
     */
    private String entityType;

    /**
     * 实体 ID。
     * 业务主键，如文章 ID "10086"。
     */
    private String entityId;

    /**
     * 指标名称
     * 如 "like", "fav"。主要用于日志打印或调试，方便人类阅读。
     * 实际计算时，消费者通常优先使用 idx 字段。
     */
    private String metric;

    /**
     * Schema 索引 (关键字段)。
     * 对应 CounterSchema.NAME_TO_IDX 中的 Value (如点赞=1)。
     * 生产者在发送前就已经查好表填入，消费者直接拿这个 int 去操作 Redis，
     * 避免了消费者再次查表的开销，提升消费吞吐量。
     */
    private int idx;

    /**
     * 操作触发者的用户 ID。
     * 用于位图（Bitmap）去重逻辑：记录“是谁”点了赞。
     */
    private long userId;

    /**
     * 计数增量 (Delta)。
     * 极度精简的设计：
     * +1 代表点赞/增加；
     * -1 代表取消点赞/减少。
     * 消费者只需执行 count = count + delta，一套逻辑同时处理增删。
     */
    private int delta;

    /**
     * 全参构造函数
     */
    public CounterEvent(String entityType, String entityId, String metric, int idx, long userId, int delta) {
        this.entityType = entityType;
        this.entityId = entityId;
        this.metric = metric;
        this.idx = idx;
        this.userId = userId;
        this.delta = delta;
    }

    /**
     * 静态工厂方法 (推荐使用)。
     * 相比 new CounterEvent(...)，语义更清晰，代码更优雅。
     * @param entityType 实体类型 (e.g., "article")
     * @param entityId   实体ID (e.g., "10086")
     * @param metric     指标名 (e.g., "like")
     * @param idx        Schema索引 (e.g., 1)
     * @param userId     操作人ID
     * @param delta      增量 (+1/-1)
     * @return 构建好的事件对象
     */
    public static CounterEvent of(String entityType, String entityId, String metric, int idx, long userId, int delta) {
        return new CounterEvent(entityType, entityId, metric, idx, userId, delta);
    }
}
