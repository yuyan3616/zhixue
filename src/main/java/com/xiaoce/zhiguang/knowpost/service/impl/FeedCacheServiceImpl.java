package com.xiaoce.zhiguang.knowpost.service.impl;

import com.xiaoce.zhiguang.common.utils.CollectionUtil;
import com.xiaoce.zhiguang.knowpost.event.CacheDoubleDeleteEvent;
import com.xiaoce.zhiguang.knowpost.event.RedisDelayQueueUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.Set;

/**
 * FeedCacheServiceImpl
 * <p>
 * Feed 流缓存一致性管理服务
 * 该类负责处理 Feed 流相关的缓存清理工作，核心通过“延时双删”策略
 * 保证在数据库更新期间，缓存数据与数据库数据的最终一致性。
 * </p>
 * @author 小策
 * @date 2026/2/6 19:54
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FeedCacheServiceImpl {

    private final StringRedisTemplate redis;
    private final RedisDelayQueueUtil delayQueueUtil;

    /**
     * 删除所有的公共 Feed 流缓存（危险操作）
     * 场景：比如运营置顶了一篇新文章，需要让所有人立刻刷出来，就得清理公共缓存。
     */
    public void deleteAllFeedCache() {
        // redis.keys(*) 这个命令就像在几百万人的电话本里，一行一行去对名字。
        // 也就是 O(N) 的复杂度。
        // 如果你的缓存里有 100万个 key，执行这行代码时，Redis 就会“卡住”几秒钟。
        // Redis 是单线程的，它卡住了，其他所有请求（登录、下单）全部都会超时报错！
        // 生产环境建议使用 SCAN 命令替代，或者维护一个专门的 Set 集合来存这些 key。
        Set<String> keys = redis.keys("feed:public:*");

        // 【小白注释】：如果找到了 key，就删掉；没找到就啥也不干
        if (CollectionUtil.isNotEmpty(keys)){
            redis.delete(keys);
        }
    }

    /**
     * 公共缓存的【延时双删】策略
     * @param delayMillis 等待时间（毫秒）
     */
    public void doubleDeleteAll(Long delayMillis){
        // 1. 立刻删除旧缓存
        deleteAllFeedCache();
        // 2. 实现异步删除
        CacheDoubleDeleteEvent event = new CacheDoubleDeleteEvent("PUBLIC", null);
        // 扔进 Redis 延时队列，方法立刻返回，不阻塞！
        delayQueueUtil.addDelayMessage(event, delayMillis);
        log.info("已发起全站缓存异步双删任务，延迟: {}ms", delayMillis);

    }

    /**
     * 删除指定用户的个人 Feed 缓存
     * 场景：用户发布了文章，或者取关了某人，需要刷新他自己的列表。
     * @param userId 用户ID
     */
    public void deleteMyFeedCache(Long userId) {
        // 拼装 key，比如 feed:mine:10086:* // 这里同样使用了 keys 命令，虽然比全量扫描好一点（范围小了），但依然有性能风险。
        // 最好是把该用户的所有缓存 key 存在一个 Set 结构里（比如 key叫 user:10086:feed_keys），直接取出来删。
        Set<String> keys = redis.keys("feed:mine:" + userId + ":*");

        if (CollectionUtil.isNotEmpty(keys)){
            redis.delete(keys);
        }
    }

    /**
     * 个人缓存的【延时双删】策略
     * @param userId 用户ID
     * @param delayMillis 等待时间
     */
    public void doubleDeleteMyFeedCache(Long userId, Long delayMillis) {
        // 1. 先删一次
        deleteMyFeedCache(userId);
        // 2. 再异步删一次
        CacheDoubleDeleteEvent event = new CacheDoubleDeleteEvent("MINE", userId);
        delayQueueUtil.addDelayMessage(event, delayMillis);
        log.info("已发起用户 {} 缓存异步双删任务，延迟: {}ms", userId, delayMillis);
    }

}