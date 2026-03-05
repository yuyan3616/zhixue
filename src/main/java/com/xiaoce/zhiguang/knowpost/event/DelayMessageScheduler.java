package com.xiaoce.zhiguang.knowpost.event;

import com.xiaoce.zhiguang.common.constant.Kafka.KafkaTopic;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * DelayMessageScheduler
 * <p>
 * 异步双删的定时任务
 *
 * @author 小策
 * @date 2026/2/6 21:21
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DelayMessageScheduler {
    private final StringRedisTemplate redis;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private static final String DELAY_QUEUE_KEY = "cache:delay:queue";
    private static final String LOCK_KEY = "lock:scheduler:delay_msg";
    private final RedissonClient redissonClient;

    // 定义 Lua 脚本对象
    private DefaultRedisScript<List> luaScript;

    /**
     * 初始化 Lua 脚本
     * 修改点：删除了 redis.call('TIME')，改为从 ARGV[2] 获取时间
     */
    @PostConstruct
    public void initLua() {
        luaScript = new DefaultRedisScript<>();
        luaScript.setResultType(List.class);
        luaScript.setScriptText(
                "local queueKey = KEYS[1]; " +
                        "local limit = tonumber(ARGV[1]); " +  // 参数1：取多少条 (20)
                        "local now = tonumber(ARGV[2]); " +    // 参数2：当前时间戳 (Java传进来的)
                        // 1. 获取分数小于等于 now 的消息
                        "local messages = redis.call('ZRANGEBYSCORE', queueKey, 0, now, 'LIMIT', 0, limit); " +
                        "if #messages > 0 then " +
                        // 2. 如果有消息，原子性地移除它们 (防止多线程重复消费)
                        "    redis.call('ZREM', queueKey, unpack(messages)); " +
                        "    return messages; " +
                        "else " +
                        "    return {}; " +
                        "end"
        );
    }

    /**
     * 每 500 毫秒执行一次搬运
     */
    @Scheduled(fixedDelay = 500)
    public void sendDelayMessage() {
        // 先“瞄一眼”有没有到期的任务
        // ZCOUNT key min max: 计算分数在 0 到 当前时间戳 之间的元素个数
        // 这是一个 O(logN) 的轻量级读操作，比抢分布式锁便宜太多了！
        long now = System.currentTimeMillis();
        Long count = redis.opsForZSet().count(DELAY_QUEUE_KEY, 0, now);

        // 如果没活干，直接返回，别去抢锁了
        if (count == null || count == 0) {
            return;
        }
        RLock lock = redissonClient.getLock(LOCK_KEY);
        try {
        // 1. 获取分布式锁 (简单实现，防止多实例并发执行)
        // 参数1 (waitTime): 0 => 拿不到锁立刻返回，不等待（因为这是定时任务，这台机器没抢到，下一次或者别的机器会抢，不用阻塞等）
        // 参数2 (leaseTime): 5秒 => 锁的自动过期时间。如果 5秒 还没执行完，锁自动释放，防止死锁。
        // 注意：如果 leaseTime 设置为 -1，Redisson 会开启“看门狗”自动续期。这里任务简单，设个固定值更省事。
        boolean isLocked = lock.tryLock(0, 5, TimeUnit.SECONDS);
        if (!isLocked) {
            return;
        }
            // 2. 准备参数
            now = System.currentTimeMillis();

            // 3. 执行 Lua 脚本
            // 参数说明：
            // KEYS[1]: DELAY_QUEUE_KEY
            // ARGV[1]: "20" (limit)
            // ARGV[2]: String.valueOf(now) (当前时间戳)
            List<String> messages = redis.execute(
                    luaScript,
                    Collections.singletonList(DELAY_QUEUE_KEY),
                    "20",
                    String.valueOf(now) // 把时间从这里传进去！
            );

            // 4. 处理结果
            if (messages == null || messages.isEmpty()) {
                return;
            }

            // 5. 发送 Kafka
            for (String message : messages) {
                try {
                    kafkaTemplate.send(KafkaTopic.DELAY_MESSAGE, message);
                    log.info("延迟消息投递成功: {}", message);
                } catch (Exception e) {
                    log.error("Kafka发送失败, message={}", message, e);
                    // 注意：这里如果发送失败，消息已经从Redis删了。
                    // 严格场景下需要做“死信队列”或“回滚重新入队”逻辑。
                }
            }
        } catch (Exception e) {
            log.error("定时任务执行异常", e);
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }
    //TODO 这里建议加一个重试机制，kafka出现问题了，能够补救，晚点有时间实现


}
