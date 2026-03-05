package com.xiaoce.zhiguang.relation.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaoce.zhiguang.common.constant.Kafka.KafkaTopic;
import com.xiaoce.zhiguang.common.utils.OutboxMessageUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * CanalOutboxConsumer 消费者
 * <p>
 * 场景说明：
 * 我们不直接在业务代码里发 Kafka 消息（因为可能会丢失），而是先把消息存到数据库的 Outbox 表。
 * Canal 监听数据库变动，把 Outbox 表的数据推送到 Kafka。
 * 这个类就是用来消费 Kafka 里这些数据的。
 * @author 小策
 * @date 2026/2/5 16:10
 */
@Service
@RequiredArgsConstructor
public class CanalOutboxConsumer {
    private final ObjectMapper objectMapper;
    private final RelationEventProcessor processor;
    @KafkaListener(topics = KafkaTopic.CANAL_OUTBOX, groupId = "relation-outbox-consumer")
    public void onMessage(String message, Acknowledgment ack) {
        try {
            // 第一步：拆外包装。
            // Canal 传过来的消息通常包了一层壳（比如包含 table, type, data 等字段），我们只需要里面的 data 行数据。
            List<JsonNode> rows = OutboxMessageUtil.extractRows(objectMapper, message);
            // 如果包裹是空的，直接签收（ACK），然后休息（return）
            if (rows.isEmpty()) {
                ack.acknowledge();
                return;
            }
            for (JsonNode row : rows) {
                JsonNode payloadNode = row.get("payload");
                if (payloadNode == null) {
                    continue;
                }
                // 翻译。
                // 把 payload 里的字符串变成我们可以操作的 RelationEvent Java 对象
                // 比如：payload 是 "{"userId":1, "targetId":2, "type":"FOLLOW"}" -> 变成 Java 对象
                RelationEvent evt = objectMapper.readValue(payloadNode.asText(), RelationEvent.class);
                processor.process(evt);
            }
            //全部搞定，签字确认！
            ack.acknowledge();
        } catch (JsonProcessingException e) {
            throw new RuntimeException(e);
        }

    }
}
