package com.xiaoce.zhiguang.counter.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaoce.zhiguang.common.constant.Kafka.KafkaTopic;
import com.xiaoce.zhiguang.common.constant.counter.CounterKeys;
import com.xiaoce.zhiguang.counter.schema.CounterSchema;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scripting.support.ResourceScriptSource;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * CounterAggregationConsumer
 * <p>
 * 核心职责：
 *  【一级缓冲】：消费 Kafka 消息，快速写入 Redis Hash 临时桶（聚合桶）。
 *  【二级刷写】：通过定时任务，将 Hash 中的增量（如 +100）合并，
 *  一次性写入紧凑的 SDS 二进制结构中。
 *
 * @author 小策
 * @date 2026/1/22 15:16
 */
@Service
public class CounterAggregationConsumer {

    // 用于将 JSON 字符串反序列化为 Java 对象
    private final ObjectMapper objectMapper;
    // 用于操作 Redis 的模板工具
    private final StringRedisTemplate redis;
    // 预加载的 Lua 脚本对象，用于执行原子计数操作
    private final DefaultRedisScript<Long> incrScript;

    // 构造函数：初始化 Redis 脚本和依赖
    public CounterAggregationConsumer(ObjectMapper objectMapper, StringRedisTemplate redis) {
        this.objectMapper = objectMapper;
        this.redis = redis;
        // 初始化 Lua 脚本
        // 作用：为了处理 20 字节的紧凑二进制格式，必须使用 Lua 在 Redis 端进行位操作
        this.incrScript = new DefaultRedisScript<>();
        this.incrScript.setResultType(Long.class);
        this.incrScript.setScriptSource(new ResourceScriptSource(new ClassPathResource("lua/incr_field.lua")));
    }

    /**
     * 阶段一：消费计数事件并写入聚合桶 (Aggregation)
     * <p>
     * 策略：
     * 不直接操作复杂的二进制 SDS，而是先在一个简单的 Hash 结构里累加。
     * 这里的 aggKey 就像一个“蓄水池”，把零散的水滴（+1）汇聚起来。
     * </p>
     *
     * @param message 事件 JSON
     * @param ack     手动提交位点（Ack机制保证数据不丢）
     */
    @KafkaListener(topics = KafkaTopic.EVENTS, groupId = "counter-agg")
    public void onMessage(String message, Acknowledgment ack) throws Exception {
        // 1. 反序列化消息
        CounterEvent evt = objectMapper.readValue(message, CounterEvent.class);

        // 2. 生成聚合桶 Key (例如: agg:v1:article:10086)
        String aggKey = CounterKeys.aggKey(evt.getEntityType(), evt.getEntityId());

        // 3. 生成 Hash 的 Field (即 Schema 中的 index，如 "1" 代表点赞)
        String field = String.valueOf(evt.getIdx());

        try {
            // 4. 写入 Redis Hash：HINCRBY aggKey 1 1
            // 这一步非常快，纯内存原子操作
            redis.opsForHash().increment(aggKey, field, evt.getDelta());
            redis.opsForSet().add(CounterKeys.aggDirtySetKey(), aggKey);
            // 5. 提交消费位点
            ack.acknowledge();
        } catch (Exception ex) {
            // 异常时不提交 Ack，Kafka 会在稍后重试该消息
        }
    }

    /**
     * 阶段二：定时刷写 (Flush)
     * <p>
     * 策略：
     * 每秒钟执行一次。将“蓄水池”里的水（增量），一口气灌入“水库”（SDS 二进制存储）。
     * 目的：减少对 SDS 进行复杂 Lua 操作的次数，降低 Redis CPU 压力。
     * </p>
     */
    @Scheduled(fixedDelay = 1000L) // 上一次执行完后隔 1000ms 再执行
    public void flush() {
        //在 onMessage 写入 aggKey 时，同时将 aggKey 放入一个 Set 集合，这里从 Set 中 pop 取值。
        //果 pop 之后，Set 里没有元素了（size = 0），Redis 内核会立即把这个 Key (agg:v1:dirty) 从数据库中抹去。
        List<String> keys = redis.opsForSet().pop(CounterKeys.aggDirtySetKey(), 1000);

        if (keys == null || keys.isEmpty()) {
            return;
        }

        // 遍历每一个有数据的聚合桶
        for (String aggKey : keys) {
            // 取出所有指标的增量 (如: { "1": 50, "2": 10 })
            Map<Object, Object> entries = redis.opsForHash().entries(aggKey);
            if (entries.isEmpty()) {
                continue;
            }

            // 解析 Key 结构，反推 SDS Key
            // aggKey: agg:v1:article:10086 -> parts: [agg, v1, article, 10086]
            String[] parts = aggKey.split(":", 4);
            if (parts.length < 4) {
                continue;
            }

            // 生成最终存储的 SDS Key (cnt:v1:article:10086)
            String cntKey = CounterKeys.sdsKey(parts[2], parts[3]);

            // 遍历增量，执行 Lua 脚本合并
            for (Map.Entry<Object, Object> e : entries.entrySet()) {
                long delta;
                try {
                    delta = Long.parseLong(String.valueOf(e.getValue()));
                } catch (NumberFormatException nfe) {
                    continue;
                }

                if (delta == 0) continue;
                String field = String.valueOf(e.getKey()); // 指标 idx
                int idx;
                try {
                    idx = Integer.parseInt(field);
                } catch (NumberFormatException nfe) {
                    continue;
                }

                try {
                    // 调用 Lua 脚本：原子性地将 delta 加到二进制串的指定位置
                    redis.execute(incrScript, List.of(cntKey),
                            String.valueOf(CounterSchema.SCHEMA_LEN), // 总长度 5
                            String.valueOf(CounterSchema.FIELD_SIZE), // 单个长度 4字节
                            String.valueOf(idx),                      // 第几个格子
                            String.valueOf(delta));                   // 加多少

                    // 刷写成功后，删除 Hash 中的这个字段，防止重复加
                    redis.opsForHash().delete(aggKey, field);
                } catch (Exception ex) {
                    // 失败则保留字段，下次循环重试
                }
            }
            // 如果聚合桶空了，删除 Key 以释放内存
            Long size = redis.opsForHash().size(aggKey);
            if (size == 0L) {
                redis.delete(aggKey);
            }
        }
    }

}