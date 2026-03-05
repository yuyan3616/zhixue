package com.xiaoce.zhiguang.common.constant.counter;

import com.xiaoce.zhiguang.counter.schema.CounterSchema;

/**
 * CounterKeys
 * <p>
 * 作用：
 * 统一管理 Redis 的 Key 命名规范（Namespace），避免代码中出现“魔法字符串”。
 * 确保所有计数相关的 Key 都遵循一致的层级结构（冒号分隔），便于运维管理和数据迁移。
 *
 * @author 小策
 * @date 2026/1/22 14:31
 */
public class CounterKeys {
    // 私有构造，禁止实例化
    private CounterKeys() {}

    /**
     * 生成【计数 SDS】的 Key。
     * 用于存储对象的“计数总量”（如：文章的点赞数=100，收藏数=50）。
     * <p>
     * 格式：cnt:{version}:{entityType}:{entityId}
     * 示例：cnt:v1:article:10086
     * </p>
     * @param entityType 实体类型（如 "article", "comment"）
     * @param entityId   实体ID
     * @return Redis String Key
     */
    public static String sdsKey(String entityType, String entityId) {
        // 引入 CounterSchema.SCHEMA_ID (v1) 是为了版本控制。
        // 如果未来数据结构变了（v2），新旧数据可以共存，互不干扰。
        return String.format("cnt:%s:%s:%s", CounterSchema.SCHEMA_ID, entityType, entityId);
    }

    /**
     * 生成【位图分片】的 Key。
     * 用于存储“用户与对象的关系”（如：用户A是否给文章B点过赞）。
     * 结合了 BitmapShard 分片逻辑，防止单个 Key 过大。
     * <p>
     * 格式：bm:{metric}:{entityType}:{entityId}:{chunk}
     * 示例：bm:like:article:10086:1 （存储 ID 在 32768~65535 之间的用户点赞状态）
     * </p>
     *
     * @param metric     指标名称（如 "like", "fav"）
     * @param entityType 实体类型
     * @param entityId   实体ID
     * @param chunk      分片号（通过 BitmapShard.chunkOf(userId) 计算得出）
     * @return Redis Bitmap Key
     */
    public static String bitmapKey(String metric, String entityType, String entityId, long chunk) {
        return String.format("bm:%s:%s:%s:%d", metric, entityType, entityId, chunk);
    }

    /**
     * 生成【聚合缓冲】的 Key。
     * 用于高并发写场景下的“缓冲桶”。
     * 当用户点赞时，先写入这个 Hash 结构，再通过定时任务刷写到 DB。
     * <p>
     * 格式：agg:{version}:{entityType}:{entityId}
     * 示例：agg:v1:article:10086
     * </p>
     *
     * @param entityType 实体类型
     * @param entityId   实体ID
     * @return Redis Hash Key
     */
    public static String aggKey(String entityType, String entityId) {
        return String.format("agg:%s:%s:%s", CounterSchema.SCHEMA_ID, entityType, entityId);
    }
    /**
     * 生成【聚合脏 Key 索引集合】的 Key。
     * <p>
     * 当我们向上面的 `aggKey` 写入数据时，同时把那个 Key 的名字记录在这里。
     * 定时任务刷写时，直接从这里弹出（Pop） Key 列表，而不需要执行 `KEYS *` 全库扫描。
     * 这是将 O(N) 复杂度优化为 O(1) 的关键设计。
     *
     *
     * @return 示例: "agg:v1:dirty"
     */
    public static String aggDirtySetKey() {
        return String.format("agg:%s:dirty", CounterSchema.SCHEMA_ID);
    }
}
