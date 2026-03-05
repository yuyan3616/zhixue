package com.xiaoce.zhiguang.knowpost.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * RedisDelayQueueUtil
 * <p>
 * TODO: 请在此处简要描述类的功能
 *
 * @author 小策
 * @date 2026/2/6 21:07
 */
@RequiredArgsConstructor
@Component
@Slf4j
public class RedisDelayQueueUtil {
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private static final String DELAY_QUEUE_KEY = "cache:delay:queue";
    /**
     * 添加延时消息到 Redis
     * @param event 消息对象
     * @param delayMillis 延迟多少毫秒
     */
    public void addDelayMessage(CacheDoubleDeleteEvent event, long delayMillis) {
        try {
        // 将消息对象转换为 JSON 字符串
            String json = objectMapper.writeValueAsString(event);
            //计算延迟时间
            long expireTime = System.currentTimeMillis() + delayMillis;
            redis.opsForZSet().add(DELAY_QUEUE_KEY, json, expireTime);
            log.info("延时消息已入列 Redis，将在 {} ms 后投递", delayMillis);
        } catch (JsonProcessingException e) {
            log.error("延时消息入列失败", e);
        }
    }


}
