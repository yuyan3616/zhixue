package com.xiaoce.zhiguang.knowpost.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaoce.zhiguang.common.constant.Kafka.KafkaTopic;
import com.xiaoce.zhiguang.knowpost.service.impl.FeedCacheServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * CacheDeleteConsumer
 * <p>
 * 异步延迟双删的消费者
 *
 * @author 小策
 * @date 2026/2/6 22:03
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CacheDeleteConsumer {

    private final FeedCacheServiceImpl feedCacheService;
    private final ObjectMapper objectMapper;


    @KafkaListener(topics = KafkaTopic.DELAY_MESSAGE , groupId = "delay-delete-cache")
    public void onMessage(String message){
        log.info("收到延时消息，开始删除缓存");
        try {
            CacheDoubleDeleteEvent event = objectMapper.readValue(message, CacheDoubleDeleteEvent.class);
            //  判断类型，执行“回马枪”（第二次删除）
            if ("PUBLIC".equals(event.getType())) {
                // 调用 Service 里的纯删除方法
                feedCacheService.deleteAllFeedCache();
                log.info("【双删完成】全站公共缓存已清理");

            } else if ("MINE".equals(event.getType())) {
                if (event.getUserId() != null) {
                    // 调用 Service 里的纯删除方法
                    feedCacheService.deleteMyFeedCache(event.getUserId());
                    log.info("【双删完成】用户 {} 缓存已清理", event.getUserId());
                }
            }
        } catch (JsonProcessingException e) {
            log.info("延迟删除失败：" + e);
        }
    }
}
