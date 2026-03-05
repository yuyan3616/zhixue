package com.xiaoce.zhiguang.counter.service;

import java.util.List;
import java.util.Map;

/**
 * ICounterService
 * <p>
 * 点赞、收藏等计数服务接口
 *
 * @author 小策
 * @date 2026/1/22 17:22
 */
public interface ICounterService {
    /**
     * 点赞：仅在之前未点赞时置位并 +1。
     * @return 是否发生状态变化（true 表示这次操作生效）
     */
    boolean like(String entityType, String entityId, long userId);

    /**
     * 取消点赞：仅在之前已点赞时清位并 -1。
     * @return 是否发生状态变化（true 表示这次操作生效）
     */
    boolean unlike(String entityType, String entityId, long userId);

    /**
     * 收藏：仅在之前未收藏时置位并 +1。
     */
    boolean fav(String entityType, String entityId, long userId);

    /**
     * 取消收藏：仅在之前已收藏时清位并 -1。
     */
    boolean unfav(String entityType, String entityId, long userId);

    /**
     * 获取指定指标的计数。
     */
    Map<String, Long> getCounts(String entityType, String entityId, List<String> metrics);

    Map<String, Map<String, Long>> getCountsBatch(String entityType, List<String> entityIds, List<String> metrics);

    /**
     * 判断是否点赞/收藏（位图）。
     */
    boolean isLiked(String entityType, String entityId, long userId);
/**
 * 判断用户是否收藏了指定实体
 * @param entityType 实体类型，如文章、视频、商品等
 * @param entityId 实体ID，用于唯一标识一个实体
 * @param userId 用户ID，用于标识当前用户
 * @return 如果用户已收藏则返回true，否则返回false
 */
boolean isFaved(String entityType, String entityId, long userId);
Map<String, Boolean> getBatchIsLiked(String entityType, List<String> entityIds, long userId);
Map<String, Boolean> getBatchIsFaved(String entityType, List<String> entityIds, long userId);


}
