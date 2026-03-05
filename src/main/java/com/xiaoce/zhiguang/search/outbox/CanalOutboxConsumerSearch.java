package com.xiaoce.zhiguang.search.outbox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaoce.zhiguang.common.constant.Kafka.KafkaTopic;
import com.xiaoce.zhiguang.common.utils.OutboxMessageUtil;
import com.xiaoce.zhiguang.search.index.SearchIndexService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * CanalOutboxConsumerSearch
 * <p>
 * 搜索索引的消费者
 * 作用：监听 Kafka 里的数据变更消息，然后去更新 Elasticsearch 索引。
 * @author 小策
 * @date 2026/2/16 21:06
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CanalOutboxConsumerSearch {
    private final ObjectMapper objectMapper;
    private final SearchIndexService indexService;
    @KafkaListener(topics = KafkaTopic.CANAL_OUTBOX, groupId = "search-index-consumer")
    public void onMessage(String message, Acknowledgment ack) {
        try {
            List<JsonNode> rows = OutboxMessageUtil.extractRows(objectMapper, message);
            // 如果拆出来是空的，说明没啥有用数据
            if (rows.isEmpty()) {
                // 直接告诉 Kafka：这条消息我“阅”了，你可以把它划掉了
                ack.acknowledge();
                return;
            }
            for (JsonNode row : rows) {
                // 从记录里拿到 "payload"（载荷），这里面存着真正的业务数据
                JsonNode payloadNode = row.get("payload");
                if (payloadNode == null) {
                    continue; // 没数据就跳过看下一条
                }
                // 注意：Outbox 模式下，payload 通常是一个 JSON 字符串，所以要再转一次
                JsonNode payload = objectMapper.readTree(payloadNode.asText());
                String entity = text(payload.get("entity"));
                // op: 操作类型，比如 "create", "update", "delete"
                String op = text(payload.get("op"));
                // id: 哪条数据变了
                Long id = asLong(payload.get("id"));
                // 关键判断：我只关心 "knowpost" (文章) 的变动。
                // 如果是用户改名、或者 ID 为空，跟我搜索索引没关系，直接忽略。
                if (!"knowpost".equals(entity) || id == null) {
                    continue;
                }
                // 如果操作是 "delete" (删除)
                if ("delete".equalsIgnoreCase(op)) {
                    // 只要 ID，去 ES 里把这篇文章标记为“已删除”
                    indexService.softDeleteKnowPost(id);
                } else {
                    // 如果是 "create" (创建) 或 "update" (更新)
                    // 只要 ID，去 ES 里把这篇文章的最新内容覆盖写入 (Upsert)
                    // 注意：这里只传 ID，indexService 会自己去数据库查最新数据的，保证数据最新
                    indexService.upsertKnowPosts(id);
                }
                // 所有的行都处理完了（或者忽略了），告诉 Kafka：
                // "这条消息我处理成功了，不要再发给我了，也不要发给别人了"
                ack.acknowledge();
            }
        }catch (Exception e){
            log.error("处理搜索模块消息失败",e);
        }
    }

/**
 * 将JsonNode对象转换为Long类型
 * @param n 输入的JsonNode对象，可能为null
 * @return 转换后的Long值，如果转换失败或输入为null则返回null
 */
    private Long asLong(JsonNode n) {
    // 检查输入是否为null
        if (n == null) {
            return null;
        }
        try {
        // 尝试将JsonNode的文本表示转换为Long类型
            return Long.parseLong(n.asText());
        } catch (Exception e) {
        // 如果转换过程中发生任何异常，返回null
            return null;
        }
    }

    /**
 * 从JsonNode节点中提取文本内容
 * @param n JsonNode节点对象，可能为null
 * @return 如果节点不为null，返回节点的文本内容；否则返回null
 */
    private String text(JsonNode n) {
    // 使用三元运算符进行判断：如果节点n为null，则返回null；否则调用节点的asText()方法返回文本内容
        return n == null ? null : n.asText();
    }

}


