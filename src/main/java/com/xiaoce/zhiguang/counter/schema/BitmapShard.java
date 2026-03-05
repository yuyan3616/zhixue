package com.xiaoce.zhiguang.counter.schema;

/**
 * BitmapShard
 * <p>
 * 位图分片配置与帮助函数类。
 * 【核心设计思想】：
 * 采用“固定分片”策略。将连续的用户 ID 分散到不同的 Redis Key 中，
 * 避免因为用户 ID 偏移量（Offset）过大导致单个 Redis String 键膨胀，
 * 从而优化内存利用率并降低单个 Key 操作的延迟。
 * @author 小策
 * @date 2026/1/22 13:51
 */public class BitmapShard {
    /**
     * 每个分片的位数（32,768 位）。
     * 换算关系：32,768 bits = 4,096 bytes = 4KB。
     * 选择 4KB 是因为 Redis 对小规模字符串（几KB）的处理性能极高，且易于内存对齐。
     */
    public static final int CHUNK_SIZE = 32_768;

    /**
     * 计算指定用户 ID 所属的分片编号（即 Redis Key 的后缀）。
     * * @param userId 用户唯一标识 ID
     * @return 分片索引（如：userId 为 40000 时，返回 1）
     */
    public static long chunkOf(long userId) {
        return userId / CHUNK_SIZE;
    }

    /**
     * 计算指定用户 ID 在其所属分片内部的位偏移量。
     * * @param userId 用户唯一标识 ID
     * @return 分片内的位索引（范围：0 ~ 32767）
     */
    public static long bitOf(long userId) {
        return userId % CHUNK_SIZE;
    }

    // 私有构造函数，防止工具类被实例化
    private BitmapShard() {}
}
