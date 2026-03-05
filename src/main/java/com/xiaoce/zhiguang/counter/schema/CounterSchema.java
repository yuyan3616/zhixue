package com.xiaoce.zhiguang.counter.schema;

import java.util.Map;
import java.util.Set;

/**
 * CounterSchema
 * <p>
 * 计数 Schema 映射及常量定义类。
 * 【设计意图】：
 * 为了极致的存储效率，我们将“点赞数”、“收藏数”等多个指标压缩存储在一个二进制块（SDS/字节数组）中。
 * 该类定义了每个指标在字节块中的“坐标”（偏移量）和“尺寸”。
 * @author 小策
 * @date 2026/1/22 14:08
 */
public class CounterSchema {
    /**
     * Schema 版本标识。
     * 用于后续升级存储格式时进行版本平滑迁移。
     */
    public static final String SCHEMA_ID = "v1";

    /**
     * 单个计数指标占用的空间大小（字节）。
     * 设置为 4 字节（Int32），意味着单个指标（如点赞数）最高支持约 21 亿。
     */
    public static final int FIELD_SIZE = 4;

    /**
     * 该 Schema 预留的指标总数。
     * 即使目前只用了点赞和收藏，我们也预先分配 5 个位置，方便未来扩展而不必迁移旧数据。
     */
    public static final int SCHEMA_LEN = 5;

    // --- 指标下标约定 (Index) ---
    // 0: read（阅读量 - 预留）
    // 1: like（点赞数）
    // 2: fav（收藏数）
    // 3: comment（评论数 - 预留）
    // 4: repost（转发数 - 预留）

    public static final int IDX_LIKE = 1;
    public static final int IDX_FAV = 2;

    /**
     * 指标名称与下标的映射表。
     * 用于将业务层传入的字符串（如 "like"）动态转换为内存中的偏移地址。
     * 前端传参通常是字符串 ?metric=like，而不是数字 ?metric=1。
     */
    public static final Map<String, Integer> NAME_TO_IDX = Map.of(
            "like", IDX_LIKE,
            "fav", IDX_FAV
    );

    /**
     * 对外公开的支持指标集合。
     * 用于前置校验前端传入的请求是否合法。
     */
    public static final Set<String> SUPPORTED_METRICS = NAME_TO_IDX.keySet();

    private CounterSchema() {}
}
