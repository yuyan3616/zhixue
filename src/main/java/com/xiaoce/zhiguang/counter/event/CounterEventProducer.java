package com.xiaoce.zhiguang.counter.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaoce.zhiguang.common.constant.Kafka.KafkaTopic;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

/**
 * CounterEventProducer
 * <p>
 * 核心职责：
 * 充当“发信人”的角色。它将 Java 对象转换成 Kafka 能听懂的字符串，
 * 并以“异步、非阻塞”的方式发送出去，确保用户点赞时不需要等待数据库更新，毫秒级响应。
 *
 * @author 小策
 * @date 2026/1/22 15:06
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CounterEventProducer {

    // Kafka 操作模板，负责网络通信
    private final KafkaTemplate<String, String> kafka;

    // JSON 序列化工具（Jackson），负责把 Java 对象转成 JSON 字符串
    private final ObjectMapper objectMapper;

    /**
     * 发布计数事件到 Kafka。
     * 这是一个“发射即不管 (Fire-and-Forget)”的操作，极大降低了接口延迟。
     *
     * @param event 计数事件（包含谁、对谁、做了什么操作、加几）
     */
    public void publish(CounterEvent event) {
        try {
            // 1. 序列化：CounterEvent对象 -> JSON字符串
            // 例如：{"entityType":"article","entityId":"10086","delta":1...}
            String payload = objectMapper.writeValueAsString(event);

            // 2. 发送消息
            // CounterTopics.EVENTS 是 Topic 名称，例如 "zhiguang-counter-events"
            // payload 是消息体
            kafka.send(KafkaTopic.EVENTS, payload);

            // 注意：KafkaTemplate.send 是异步的，它会立刻返回，不会卡住主线程。

        } catch (JsonProcessingException e) {
            // 3. 异常处理
            // 如果序列化失败（极少发生），记录错误日志。
            // 策略：通常计数业务允许极低概率的丢失（比如 0.01%），所以这里捕获异常不抛出，
            // 避免因为一个点赞统计失败导致整个“文章详情接口”报错，影响用户体验。
            log.error("计数事件序列化失败: event={}", event, e);
        }
    }
}
