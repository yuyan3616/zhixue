package com.xiaoce.zhiguang.counter.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaoce.zhiguang.common.constant.Kafka.KafkaTopic;
import com.xiaoce.zhiguang.common.constant.counter.CounterKeys;
import com.xiaoce.zhiguang.counter.schema.CounterSchema;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.scripting.support.ResourceScriptSource;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * CounterRebuildConsumer
 * <p>
 * 核心作用：时光机。当 Redis 数据完全丢失或不可信时，通过回放 Kafka 里的所有历史消息，
 * 重新计算数据的最终状态，并直接写入到底层持久化存储（SDS）中。
 *
 * @author 小策
 * @date 2026/1/22 16:56
 */
@Service
// 只有在 application.yml 中显式配置了 counter.rebuild.enabled = true 时，这个类才会被加载。
// 防止平时正常运行时误开启，导致资源浪费或数据重复累加。
@ConditionalOnProperty(name = "counter.rebuild.enabled", havingValue = "true")
public class CounterRebuildConsumer {
    // 用于将 JSON 字符串反序列化为 Java 对象
    private final ObjectMapper objectMapper;
    // 用于操作 Redis 的模板工具
    private final StringRedisTemplate redis;
    // 预加载的 Lua 脚本对象，用于执行原子计数操作
    private final DefaultRedisScript<Long> incrScript;

    // 构造函数注入依赖
    public CounterRebuildConsumer(ObjectMapper objectMapper, StringRedisTemplate redis) {
        this.objectMapper = objectMapper;
        this.redis = redis;
        // 初始化 Lua 脚本包装器
        this.incrScript = new DefaultRedisScript<>();
        // 设置脚本执行后的返回值类型为 Long
        this.incrScript.setResultType(Long.class);
        // 加载脚本内容（即下面定义的 INCR_FIELD_LUA 字符串）
        this.incrScript.setScriptSource(new ResourceScriptSource(new ClassPathResource("lua/incr_field.lua")));
    }

    /**
     * Kafka 消息监听器
     * 作用：接收计数变更事件，并在 Redis/SDS 中执行具体的加减操作。
     */
    @KafkaListener(
            topics = KafkaTopic.EVENTS,        // 监听的主题：比如 "zhiguang-count-event"
            groupId = "counter-rebuild",          // ⚠️【独立编队】：使用独立的消费者组 ID，这样它的消费进度不会影响正常的业务消费者。
            properties = {"auto.offset.reset=earliest"} // ⚠️【时光倒流】：强制从该主题的最早一条消息开始消费（哪怕是去年的消息），确保数据全量恢复。
    )
    public void onMessage(String message, Acknowledgment ack) throws Exception {
        // 1. 反序列化：将 Kafka 里的 JSON 字符串转为 CounterEvent 事件对象
        // 例如：{"entityType":"note", "entityId":1001, "idx":1, "delta":1}
        CounterEvent evt = objectMapper.readValue(message, CounterEvent.class);

        // 2. 生成 Key：这里使用的是 SDS 专用的 Key (Simple Data Store)
        // 区别：平时业务用的是缓存 Key，这里直接写到底层持久化层，作为数据的“最终事实”。
        String cntKey = CounterKeys.sdsKey(evt.getEntityType(), evt.getEntityId());

        try {
            // 3. 执行 Lua 脚本（原子操作）
            // 为什么用 Lua？为了保证“读取-修改-写入”这三步是不可打断的原子操作。
            redis.execute(incrScript,
                    List.of(cntKey), // KEYS[1]: Redis 中的 Key
                    // ARGV[1]: Schema 总长度（预留了几个格子）
                    String.valueOf(CounterSchema.SCHEMA_LEN),
                    // ARGV[2]: 每个格子的大小（固定 4 字节）
                    String.valueOf(CounterSchema.FIELD_SIZE),
                    // ARGV[3]: 当前操作的是哪个指标（1=点赞, 2=收藏...）
                    String.valueOf(evt.getIdx()),
                    // ARGV[4]: 变动值（+1 或 -1）
                    String.valueOf(evt.getDelta()));

            // 4. 手动提交偏移量 (ACK)
            // 告诉 Kafka：“这条历史消息我已经处理好了，不要再发给我了”。
            // 如果代码执行到这里没报错，说明 Redis 写入成功。
            ack.acknowledge();
        } catch (Exception ex) {
            // 5. 异常处理
            // 如果 Redis 写入失败，这里捕获异常且【不执行 ack.acknowledge()】。
            // 这样 Kafka 认为这条消息没处理成功，稍后会重新发过来（重试机制），保证数据不丢失。
            // 实际生产中可能需要打印日志。
        }
    }

}
