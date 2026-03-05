package com.xiaoce.zhiguang.counter.service.impl;

import com.xiaoce.zhiguang.common.constant.counter.CounterKeys;
import com.xiaoce.zhiguang.common.exception.BusinessException;
import com.xiaoce.zhiguang.common.exception.ErrorCode;
import com.xiaoce.zhiguang.counter.event.CounterEvent;
import com.xiaoce.zhiguang.counter.event.CounterEventProducer;
import com.xiaoce.zhiguang.counter.schema.BitmapShard;
import com.xiaoce.zhiguang.counter.schema.CounterSchema;
import com.xiaoce.zhiguang.counter.service.ICounterService;
import org.redisson.api.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.scripting.support.ResourceScriptSource;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * CounterService
 * <p>
 *  内容实体计数服务实现（位图事实 + 事件聚合 + SDS 汇总）。
 *  职责
 *  - 位图原子切换并产出计数事件（幂等）；
 *  - 读取汇总计数（SDS），异常时基于位图分片重建；
 *  - 批量读取优化与“是否点赞/收藏”判定。
 *
 * @author 小策
 * @date 2026/1/22 17:25
 */
@Service
public class CounterService implements ICounterService {
    /**
     * Redis字符串操作模板，用于执行Redis字符串相关的操作
     */
    private final StringRedisTemplate redis;
    /**
     * Redis脚本执行器，用于执行自定义的Lua脚本，这里用于执行切换操作的脚本
     * 脚本返回值为Long类型
     */
    private final DefaultRedisScript<Long> toggleScript;
    /**
     * 计数器事件生产者，用于产生计数器相关的事件
     */
    private final CounterEventProducer eventProducer;
    /**
     * 应用事件发布器，用于发布应用级别的事件
     */
    private final ApplicationEventPublisher eventPublisher;
    /**
     * Redisson客户端，提供了丰富的Redis操作API，支持分布式功能
     */
    private final RedissonClient redisson;
    /**
     * 1. 分布式锁超时时间 (Lock TTL)
     * 作用：防止死锁。如果重建程序在处理某条数据时突然宕机，锁会在 5秒 后自动释放，
     * 避免这条数据被永久锁定，其他节点无法接手处理。
     */
    @Value("${counter.rebuild.lock.ttl-ms:5000}")
    private long lockTtlMs;
    /**
     * 2. 限流速率 (Rate Limit Permits)
     * 作用：在每个时间窗口内，允许通过多少个请求。
     * 默认值 3 表示极低速模式，保护刚重启的脆弱数据库不被洪峰流量冲垮。
     */
    @Value("${counter.rebuild.rate.permits:3}")
    private int ratePermits;
    /**
     * 3. 限流窗口 (Rate Limit Window)单位：秒。结合上面的配置，意味着 "每 10 秒只允许处理 3 条消息"。
     */
    @Value("${counter.rebuild.rate.window-seconds:10}")
    private int rateWindowSeconds;
    /**
     * 4. 退避策略基准时间 (Backoff Base)
     * 作用：当处理失败需要重试时，第一次等待 500ms，第二次等待 1000ms...
     * 避免失败后立即重试导致 CPU 飙升或数据库压力过大。
     */
    @Value("${counter.rebuild.backoff.base-ms:500}")
    private long backoffBaseMs;
    /**
     * 5. 退避策略最大时间 (Backoff Max)
     * 作用：重试等待时间的上限。不管失败多少次，最多只等待 30秒，防止等待时间过长。
     */
    @Value("${counter.rebuild.backoff.max-ms:30000}")
    private long backoffMaxMs;

    public CounterService(StringRedisTemplate redis, CounterEventProducer eventProducer, ApplicationEventPublisher eventPublisher,
                          RedissonClient redisson) {
        this.redis = redis;
        this.eventProducer = eventProducer;
        this.eventPublisher = eventPublisher;
        this.redisson = redisson;
        this.toggleScript = new DefaultRedisScript<>();
        this.toggleScript.setResultType(Long.class);
        // 位图状态原子切换，仅在状态变化时返回 1
        this.toggleScript.setScriptSource(new ResourceScriptSource(new ClassPathResource("lua/toggle.lua")));
    }
/**
 * 切换用户对实体（如笔记、评论等）的互动状态（如点赞、收藏等）
 * 该方法通过 Redis Bitmap 实现高效的状态切换，并保证操作的最终一致性
 *
 * @param entityType 实体类型（如"note"、"comment"等）
 * @param entityId 实体ID（如笔记ID、评论ID等）
 * @param userId 用户ID
 * @param metric 指标类型（如"like"、"favorite"等）
 * @param idx 指标索引
 * @param add true表示添加互动（如点赞），false表示取消互动（如取消点赞）
 * @return 操作是否成功执行（true表示状态确实发生了改变，false表示重复操作）
 */
    private boolean toggle(String entityType, String entityId, long userId, String metric, int idx, boolean add) {
        // 1. 分片定位 (Sharding)
        // 为了防止单个 Bitmap Key 过大 (BigKey)，我们将用户按 ID 切分成多个小块 (Chunk)。
        // 比如：ID 为 10000 的用户，可能落在第 5 个 Chunk 的第 0 位。
        long chunk = BitmapShard.chunkOf(userId);
        // 计算在分片内的具体位偏移量
        long bit = BitmapShard.bitOf(userId);
        // 拼装分片后的 Redis Key，例如: "u:like:note:1001:5"
        // 这样就把流量分散到了多个 Key 上，避免单点热点。
        String bitmapKey = CounterKeys.bitmapKey(metric, entityType, entityId, chunk);
        //执行lua脚本
        // 准备 Key 列表
        List<String> keys = List.of(bitmapKey);
        // 准备参数列表：[位偏移量, 动作指令]
        List<String> args = List.of(String.valueOf(bit), add ? "add" : "remove");
        // 执行 Lua 脚本，并获取结果
        // 返回值 changed:
        //   1 = 状态真的改变了 (例如从“未赞”变成“已赞”)
        //   0 = 状态没变 (例如已经是“已赞”，用户又点了一次)
        Long changed = redis.execute(toggleScript, keys, args.toArray());
        // 只有当 redis 返回 1 时，才视为有效操作。
        // 这一步直接过滤掉了用户的重复点击，极大减轻了后续系统的压力。
        boolean ok = changed != null && changed == 1L;
        if (ok) {
            // 计算增量值：点赞就是 +1，取消就是 -1
            int delta = add ? 1 : -1;
            // 【异步写】：发送消息到 Kafka
            // 作用：负责数据的“持久化”和“最终一致性”。
            // 注意：这里按 EntityId 进行分区发送，保证对同一个笔记的操作是有序的。
            eventProducer.publish(CounterEvent.of(entityType, entityId, metric, idx, userId, delta));
            // 【本地读】：发布 Spring 本地事件
            // 作用：负责“实时反馈”。
            // 1. 触发 WebSocket 推送给前端，让图标变亮。
            // 2. 清理本地 Caffeine 缓存，防止用户刷新看到旧数据。
            eventPublisher.publishEvent(CounterEvent.of(entityType, entityId, metric, idx, userId, delta));
        }
        return ok;
    }
    /**
     * 读取 SDS 原始字节（固定结构，长度=字段数×4）。
     */
    private byte[] getRaw(String key) {
        return redis.execute((RedisCallback<byte[]>) connection ->
                connection.stringCommands().get(key.getBytes(StandardCharsets.UTF_8)));
    }
    /**
     * 是否处于指数退避期：期间跳过重建并返回降级结果。
     * 限流与指数退避：避免在热点实体上触发重建风暴
     * 在去修数据之前，先看一眼是不是正在“冷却期”（CD时间）。如果还在冷却期，就直接放弃，别去凑热闹。
     * @param entityType 实体类型（如"note"、"comment"等）
     * @param entityId 实体ID（如笔记ID、评论ID等）
     * @return true表示处于冷却期，false表示可以继续处理
     */
    private boolean inBackOff(String entityType, String entityId) {
        String bKey = String.format("backoff:sds-rebuild:until:%s:%s", entityType, entityId);
        // 1. 获取 Redisson 的 Bucket 对象 (对应 Redis 的 String 结构)
        RBucket<Long> bucket = redisson.getBucket(bKey);
        // 2. 获取当前时间戳
        Long until = bucket.get();
        // 3. 判断是否在冷却期
        return until != null && System.currentTimeMillis() < until;
    }
    /**
     * 检查是否被限流器允许通行。
     * <p>
     * 采用 Redisson 的分布式限流器 (RRateLimiter)，基于“令牌桶算法” (Token Bucket)。
     * 作用：确保对同一个 entityId 的重建操作，在指定时间窗口内不超过 N 次。
     * @param entityType 实体类型 (如 "article")
     * @param entityId   实体ID (如 "10086")
     * @return true-允许通行 (拿到令牌); false-被限流 (无令牌)
     */

    private boolean allowedByRateLimiter(String entityType, String entityId) {
        // 1. 生成限流器的 Key
        // 格式：rl:sds-rebuild:article:10086 (rl = Rate Limit)
        // 每一个实体都有一个独立的限流器，互不影响。
        String rlKey = String.format("rl:sds-rebuild:%s:%s", entityType, entityId);
        // 2. 获取限流器对象
        // 这只是一个 Java 对象代理，此时 Redis 里可能还没有这个 Key。
        RRateLimiter limiter = redisson.getRateLimiter(rlKey);
        // 3. 初始化限流规则 (Lazy Initialization)
        // trySetRate 的作用是：如果 Redis 里这个限流器不存在，就创建并设置规则；如果已存在，则什么都不做。
        // RateType.OVERALL: 全局限流。无论有多少个 Java 服务节点，所有节点加起来的总速率受控。
        // ratePermits: 桶的大小（例如：5 个令牌）。
        // rateWindowSeconds: 时间窗口（例如：10 秒）。
        // 含义：每 10 秒内，最多允许 5 次操作。
        limiter.trySetRate(RateType.OVERALL, ratePermits, Duration.ofSeconds(rateWindowSeconds));
        // 4. 尝试获取 1 个令牌
        // 这是一个非阻塞调用。
        // 如果桶里有令牌，拿走 1 个，返回 true (放行)。
        // 如果桶是空的，立刻返回 false (拦截)。
        return limiter.tryAcquire(1);

    }
    /**
     * 升级（增加）退避等待时间。
     * <p>
     * 采用“指数退避算法”计算下一次允许执行的时间点。
     * 随着连续失败次数增加，等待间隔会成倍增长 (Base * 2^N)，直到达到最大上限。
     * @param entityType 实体类型 (如 "article")
     * @param entityId   实体ID (如 "10086")
     */

    private void escalateBackoff(String entityType, String entityId) {
        // 1. 定义两个 Key
        // eKey (Exponent Key): 记录当前的“退避等级”（即连续失败了多少次）
        // 格式示例: backoff:sds-rebuild:exp:article:10086
        String eKey = String.format("backoff:sds-rebuild:exp:%s:%s", entityType, entityId);
        // uKey (Until Key): 记录“冷却截止时间戳”（在该时间点前禁止操作）
        // 格式示例: backoff:sds-rebuild:until:article:10086
        String uKey = String.format("backoff:sds-rebuild:until:%s:%s", entityType, entityId);
        // 2. 获取 Redis Bucket 对象 (Redisson 的 String 类型包装)
        RBucket<Integer> expB = redisson.getBucket(eKey);
        RBucket<Long> untilB = redisson.getBucket(uKey);
        // 3. 读取当前的失败等级
        Integer exp = expB.get();
        // 4. 计算新的失败等级 (核心逻辑)
        // exp == null ? 0 : exp + 1 -> 如果是第一次失败，等级设为0；否则在原等级上 +1
        // Math.min(..., 10) -> “封顶策略”。防止失败次数过多导致数字溢出或等待时间过长。
        // 这里限制最大指数为 10 (即最多放大 2^10 = 1024 倍)
        int nextExp = Math.min(exp == null ? 0 : exp + 1, 10);
        // 5. 计算具体的延迟毫秒数 (指数算法)
        // 1L << nextExp -> 位运算，等价于 2 的 nextExp 次方 (2^0=1, 2^1=2, 2^2=4...)
        // backoffBaseMs -> 基础等待时间 (比如 1000ms)
        // Math.min(..., backoffMaxMs) -> “时间封顶”。即使指数算出来很大，也不超过最大允许等待时间 (比如 1小时)
        long delay = Math.min(backoffBaseMs * (1L << nextExp), backoffMaxMs);
        // 6. 计算“解禁”的具体时刻 (当前时间 + 延迟时间)
        long until = System.currentTimeMillis() + delay;
        // 7. 更新 Redis 状态
        // 更新失败等级：让下一次失败时基于这个新等级继续翻倍
        // (注意：这里通常建议也给 expB 设置一个较长的 TTL，防止 key 永久残留)
        expB.set(nextExp);
        // 更新阻断阀门：写入截止时间戳
        // Duration.ofMillis(delay + 1000) -> 设置 Redis Key 的物理过期时间 (TTL)。
        // 为什么是 delay + 1000？
        // 是为了给系统留一点缓冲 (Buffer)，保证 Key 在逻辑过期后，物理上也能自动删除，避免垃圾堆积。
        // 当这个 Key 自动消失或者时间戳过期后，业务就可以再次重试了。
        untilB.set(until, Duration.ofMillis(delay + 1000));
    }
    /**
     * 基于位图分片进行管道化 BITCOUNT 汇总。
     * <p>
     * 作用：这是“真理之源”。当 SDS 计数丢失或需要校准时，调用此方法。
     * 它通过统计 Bitmap 中所有被置为 1 的位数，计算出绝对准确的去重总数。
     */
    private long bitCountShardsPipelined(String metric, String entityType, String entityId) {
        // 1. 构造匹配模式 (Pattern)
        // 我们要找的是：某篇文章 (eid) 的 某个指标 (metric) 的 所有分片 (*)。
        // 结果类似：bm:like:article:10086:*
        // 这里的 * 是通配符，代表“不管分片号是 0 还是 100，我全都要”。
        String pattern = String.format("bm:%s:%s:%s:*", metric, entityType, entityId);
        // 2. 扫描所有分块 Key (注意：生产环境有风险)
        // redis.keys(pattern) 会去 Redis 里把匹配这个模式的所有 Key 找出来。
        // 返回结果集：[bm:like:article:10086:0, bm:like:article:10086:1, ...]
        // ⚠️ 警告：生产环境千万别用 keys()！因为是 O(N) 扫描。
        // ✅ 建议：维护一个 Set 集合 (如 bm_idx:like:article:10086) 专门存有哪些分片 ID。
        Set<String> keys = redis.keys(pattern);
        if (keys.isEmpty()) {
            return 0L;
        }
        // 3. 构造管道 (Pipeline)
        // 为什么要用管道？
        // 如果有 100 个分片，普通做法需要发 100 次网络请求，一来一回耗时极长。
        // Pipeline 做法：把这 100 个 BITCOUNT 命令打包成一辆“大卡车”，一次性发给 Redis。
        // Redis 执行完 100 个命令后，把 100 个结果打包一次性发回来。
        List<Object> res = redis.executePipelined((RedisCallback<Object>) connection -> {
            for (String key : keys) {
                // connection.stringCommands() 是底层操作接口。
                // bitCount 作用：数一下这个 Key 的二进制里有多少个 1。
                // 比如二进制是 00101100，bitCount 结果就是 3。
                // 注意：这里没有返回值，命令只是被“暂存”进了管道里。
                connection.stringCommands().bitCount(key.getBytes(StandardCharsets.UTF_8));
            }
            // 回调函数必须返回 null，真正的结果在 res 列表里。
            return null;
        });
        // 统计总和
        long sum = 0L;
        // 处理管道返回的结果列表
        // res 里的内容顺序和我们发送命令的顺序是一样的。
        // 比如：[第0片结果, 第1片结果, 第2片结果...]
        for (Object o : res) {
            // 类型检查：Redis 返回的 bitCount 结果通常是 Long 类型。
            // 使用 Java 16+ 的 instanceof 模式匹配语法
            if (o instanceof Number n) {
                // 累加每个分片的计数
                sum += n.longValue();
            }
        }
        // 8. 返回最终的精准总数
        return sum;
    }
    /**
     * 将一个长整型数值（逻辑上的无符号32位整数）以【大端序 Big-Endian】写入字节数组。
     * <p>
     * 作用：把一个数字拆成 4 个字节存起来。
     * 比如数字 305419896 (十六进制 0x12345678)
     * 写入后 buf 变成: [0x12, 0x34, 0x56, 0x78]
     * @param buf 目标字节数组（容器）
     * @param off 写入的起始偏移量（从数组的第几个格子开始写）
     * @param val 要写入的数值（使用 long 是为了容纳无符号 32 位最大值 42亿）
     */
    private void writeInt32BE(byte[] buf, int off, long val) {
        // 1. 【安全钳位】
        // 我们的目标是存 4 个字节，最大只能表示 0xFFFFFFFF (约42.9亿)。
        // 如果传入的数比 0 还小，就当 0 处理；
        // 如果传入的数比 42亿 还大，就截断成 42亿。
        // 0xFFFF_FFFFL 是 32 位无符号整数的最大值。
        long n = Math.max(0, Math.min(val, 0xFFFF_FFFFL));

        // 2. 【高位拆解】写入第 1 个字节 (最高位)
        // 举例 n = 0x12345678
        // 右移 24 位 -> 0x00000012
        // 强转 byte -> 0x12 (存入 buf[off])
        buf[off] = (byte) ((n >>> 24) & 0xFF);

        // 3. 写入第 2 个字节
        // 右移 16 位 -> 0x00001234
        // & 0xFF 掩码操作 -> 0x34 (把前面的 12 遮掉，只留最后 8 位) 0xFF: 00000000 00000000 00000000 11111111
        buf[off + 1] = (byte) ((n >>> 16) & 0xFF);

        // 4. 写入第 3 个字节
        // 右移 8 位 -> 0x00123456
        // & 0xFF -> 0x56
        buf[off + 2] = (byte) ((n >>> 8) & 0xFF);

        // 5. 【低位拆解】写入第 4 个字节 (最低位)
        // 不用移位，直接取最后 8 位
        // 0x12345678 & 0xFF -> 0x78
        buf[off + 3] = (byte) (n & 0xFF);
    }

/**
 * 设置Redis中的键值对，键为String类型，值为字节数组类型
 * @param keys Redis中的键，使用String类型
 * @param vals Redis中的值，使用字节数组类型
 */
    private void setRaw(String keys, byte[] vals) {
        // 使用Redis执行回调操作
        redis.execute((RedisCallback<Void>) connection -> {
            // 将键转换为UTF-8编码的字节数组，并设置对应的值
            connection.stringCommands().set(keys.getBytes(StandardCharsets.UTF_8), vals);
            return null; // RedisCallback的返回类型为Void，因此返回null
        });
    }
    /**
     * 重置指数退避（Exponential Backoff）状态。
     * <p>
     * 场景：当 SDS 重建成功后调用。
     * 作用：清除之前的“连续失败次数”和“冻结截止时间”，
     * 确保下一次触发重建时，是从 0 开始计算等待时间，而不是继承之前的惩罚。
     @param entityType 实体类型 (如 "article")
     @param entityId   实体ID (如 "10086")
     */
    private void resetBackoff(String entityType, String entityId) {
        // 1. 构造 Key：记录“连续失败了多少次” (Exponent)
        // 比如：backoff:sds-rebuild:exp:article:10086 -> 值可能是 3 (代表连跪3次)
        String eKey = String.format("backoff:sds-rebuild:exp:%s:%s", entityType, entityId);

        // 2. 构造 Key：记录“下次允许重试的时间戳” (Until)
        // 比如：backoff:sds-rebuild:until:article:10086 -> 值可能是 1718888888000
        String uKey = String.format("backoff:sds-rebuild:until:%s:%s", entityType, entityId);
        // 3. 删除“失败次数”记录
        try {
            // 使用 Redisson 的 Bucket 接口直接删除 Key
            // 相当于 Redis 命令：DEL backoff:sds-rebuild:exp:article:10086
            redisson.getBucket(eKey).delete();
        } catch (Exception ignore) {
            // 4. 【容错处理】
            // 如果删除失败（比如 Redis 连不上，或者 Key 本来就不存在），
            // 这里的策略是“忽略错误”。因为清理善后工作不应该影响主业务的成功状态。
        }
        // 5. 删除“禁闭时间”记录
        try {
            // 相当于 Redis 命令：DEL backoff:sds-rebuild:until:article:10086
            redisson.getBucket(uKey).delete();
        } catch (Exception ignore) {
            // 同上，忽略删除过程中的异常
        }
    }
    /**
     * 从字节数组中读取一个 32 位的整数（以大端序 Big-Endian 解析）。
     * <p>
     * 作用：将 4 个连续的字节合并成一个 long 类型数值。
     * 为什么返回 long？
     * 因为 Java 的 int 是有符号的（最大 21 亿），而 Redis 或网络协议里的 32 位整数通常是无符号的（最大 42 亿）。
     * 为了防止读取超过 21 亿的数字时变成负数，必须用容量更大的 long 来接收。
     * @param raw 原始字节数组（数据源）
     * @param off 读取的起始偏移量（从数组的第几个位置开始读）
     * @return 组装好的长整型数值（逻辑上的无符号 32 位整数）
     */
    private long readInt32BE(byte[] raw, Integer off) {
        return // 1. 读取第 1 个字节 (最高位)
                // & 0xFFL 的作用：将 byte 强转为 long 并消除符号位（防止负数补1），变成纯净的 0~255 数值。
                // << 24 的作用：把它推到最左边（高位），对应 32 位整数的第 24~31 位。
                (raw[off] & 0xFFL) << 24 |
                 // 2. 读取第 2 个字节 (次高位)
                 // 把它推到中间左边，对应第 16~23 位。
                 (raw[off + 1] & 0xFFL) << 16 |
                // 3. 读取第 3 个字节 (次低位)
                 // 把它推到中间右边，对应第 8~15 位。
                 (raw[off + 2] & 0xFFL) << 8 |
                 // 4. 读取第 4 个字节 (最低位)
                 // 不需要移位，直接放在最后，对应第 0~7 位。
                 (raw[off + 3] & 0xFFL);
    }

/**
 * 获取指定key中offset位对应的bit值
 * @param key Redis中的键值
 * @param offset 要获取的bit位置的偏移量
 * @return 返回指定位置的bit值，true表示1，false表示0
 */
    private boolean getBit(String key, long offset) {
    // 使用Redis执行回调操作，获取指定key和offset位置的bit值
        Boolean result = redis.execute((RedisCallback<Boolean>) connection ->
            // 将key转换为UTF-8编码的字节数组，然后调用getBit方法获取指定位置的bit值
            connection.stringCommands().getBit(key.getBytes(StandardCharsets.UTF_8), offset));
        return Boolean.TRUE.equals(result);
    }
    /**
 * 点赞方法
 * @param entityType 实体类型，例如帖子、评论等
 * @param entityId 实体ID，标识具体是哪个实体
 * @param userId 用户ID，执行点赞操作的用户
 * @return 返回操作结果，true表示操作成功，false表示操作失败
 */
    @Override
    public boolean like(String entityType, String entityId, long userId) {
    // 调用toggle方法执行点赞/取消点赞操作
    // 参数说明：
    // entityType - 实体类型
    // entityId - 实体ID
    // userId - 用户ID
    // "like" - 操作类型为点赞
    // CounterSchema.IDX_LIKE - 点赞计数器索引
    // true - 表示这是一个增加操作（点赞）
        return toggle(entityType, entityId, userId, "like", CounterSchema.IDX_LIKE,true);
    }
/**
 * 取消点赞功能的方法实现
 * @param entityType 实体类型，表示被点赞对象的类型（如文章、评论等）
 * @param entityId 实体ID，表示被点赞对象的唯一标识
 * @param userId 用户ID，执行取消点赞操作的用户标识
 * @return 返回操作结果，true表示取消点赞成功，false表示失败
 * 该方法实际上是调用toggle方法，将like操作设置为false，实现取消点赞的效果
 */
    @Override
    public boolean unlike(String entityType, String entityId, long userId) {
        return toggle(entityType, entityId, userId, "like", CounterSchema.IDX_LIKE,false);
    }

/**
 * 收藏/取消收藏方法
 * @param entityType 实体类型
 * @param entityId 实体ID
 * @param userId 用户ID
 * @return 操作结果，true表示成功，false表示失败
 */
    @Override
    public boolean fav(String entityType, String entityId, long userId) {
    // 调用toggle方法执行收藏/取消收藏操作
    // 参数包括：实体类型、实体ID、用户ID、操作类型("fav")、计数器索引、是否增加计数
        return toggle(entityType, entityId, userId, "fav", CounterSchema.IDX_FAV,true);
    }


    /**
     * 取消收藏的方法
     * @param entityType 实体类型，例如帖子、评论等
     * @param entityId 实体ID，表示具体要操作的实体
     * @param userId 用户ID，表示执行操作的用户
     * @return 返回一个布尔值，表示操作是否成功
     */
    @Override
    public boolean unfav(String entityType, String entityId, long userId) {
        return toggle(entityType, entityId, userId, "fav", CounterSchema.IDX_FAV,false);
    }
    /**
     * 获取指定实体的计数指标（核心读取方法）
     * * 设计思想：
     * 1. 优先读取 SDS (Small Data Structure) 紧凑二进制缓存，速度极快。
     * 2. 如果缓存失效或格式错误，触发“灾难恢复流程” (Rebuild)，从底层位图 (Bitmap) 重新计算。
     * 3. 内置了“三级防雪崩机制”：指数退避 (Backoff) -> 限流 (RateLimiter) -> 分布式锁 (Redisson Lock)。
     * @param entityType 实体类型 (如 "note", "user")
     * @param entityId   实体ID
     * @param metrics    需要查询的指标列表 (如 ["like_count", "view_count"])
     * @return 计数结果 Map
     */
    @Override
    public Map<String, Long> getCounts(String entityType, String entityId, List<String> metrics) {
        String sdsKey = CounterKeys.sdsKey(entityType, entityId);
        // 计算理论上的二进制数据长度。
        // SCHEMA_LEN 是指标总数(如5个), FIELD_SIZE 是每个指标占用的字节数(如4字节)。
        // 如果拿到的数据长度不对，说明 Schema 可能变更了，或者数据损坏了。
        int expectedLen = CounterSchema.SCHEMA_LEN * CounterSchema.FIELD_SIZE;
        byte[] raw = getRaw(sdsKey);
        boolean needBuild = raw == null || raw.length != expectedLen;
        //needBuild == True,代表需要重建，即redis中没有数据，或者说数据出错了
        Map<String, Long> result = new LinkedHashMap<>();
        if (needBuild) {
            // --- 防线 1: 指数退避 (Exponential Backoff) ---
            // 检查该实体是否处于“冷却期”。
            // 如果之前重建失败过，或者并发太高，系统会给它贴个“免战牌”。
            // 如果正在冷却，直接返回 0，保护数据库不被连续重试打死。
            if (inBackOff(entityType, entityId)) {
                for (String m : metrics) {
                    //点赞，或者收藏总数设置为0
                    result.put(m, 0L);
                }
                return result;
            }
            // --- 防线 2: 令牌桶限流 (Rate Limiter) ---
            // 限制重建操作的频率 (例如每秒只允许 10 次重建)。
            // 如果超限，说明流量太大，触发“升级退避”(延长冷却时间)，并返回 0。
            if (!allowedByRateLimiter(entityType, entityId)) {
                escalateBackoff(entityType, entityId); // 惩罚：延长冷却时间
                for (String m : metrics) {
                    //点赞，或者收藏总数设置为0
                    result.put(m, 0L);
                }
                return result;
            }
            // --- 防线 3: 分布式锁 (Distributed Lock) ---
            // 构造锁 Key (例如: "lock:sds-rebuild:note:1001")
            String lockKey = String.format("lock:sds-rebuild:%s:%s", entityType, entityId);
            RLock lock = redisson.getLock(lockKey);
            boolean locked = false;
            try {
                // 尝试获取锁：
                // waitTime = 0: 立即返回，不等待 (Fail-fast 机制)。
                // leaseTime = -1 (默认): 开启“看门狗”(Watchdog)，只要线程活着，锁会自动续期，防止业务没执行完锁就过期了。
                locked = lock.tryLock(0L, TimeUnit.MILLISECONDS);
                // 如果没抢到锁，说明有别的线程正在重建，我没必要凑热闹。
                // 同时也视为一种压力信号，升级退避等级，返回 0。
                if (!locked) {
                    escalateBackoff(entityType, entityId); // 惩罚：延长冷却时间
                    for (String m : metrics) {
                        //点赞，或者收藏总数设置为0
                        result.put(m, 0L);
                    }
                    return result;
                }
                // 执行核心重建逻辑
                // 创建一个新的空白字节数组
                byte[] newSds = new byte[expectedLen];
                // 记录哪些指标被成功重建了，用于后续清理聚合层
                List<String> rebuildFields = new ArrayList<>();
                for (String metric : metrics) {
                    // 将指标名(如 "like") 转换为索引(如 1)
                    Integer idx = CounterSchema.NAME_TO_IDX.get(metric);
                    if (idx == null) {
                        continue; // 忽略未知指标
                    }
                    long sum = bitCountShardsPipelined(metric, entityType, entityId);
                    // 将计算出的 long 类型总数，写入 byte 数组的指定位置 (大端序写入 4 字节)。
                    // 相当于 newSds[offset] = sum ,这一步主要是修改newSds里面的值
                    writeInt32BE(newSds, idx * CounterSchema.FIELD_SIZE, sum);
                    result.put(metric, sum);
                    rebuildFields.add(String.valueOf(idx));
                }
                // 将重建好的二进制数据写回 Redis SDS Key。
                // 此时缓存已恢复最新状态。
                setRaw(sdsKey, newSds);
                // 清理聚合层 (Aggregation Buffer) 的脏数据。
                // 解释：aggKey 存放的是临时的增量计数。既然我们刚才已经从最底层的 Bitmap
                // 重新算出了绝对总数，那么 Agg 层里的旧增量就失效了，必须删掉，
                // 否则下次 Merge 时会导致重复相加。
                if (!rebuildFields.isEmpty()) {
                    String aggKey = CounterKeys.aggKey(entityType, entityId);
                    redis.opsForHash().delete(aggKey, rebuildFields.toArray());
                }
                // 重建成功，清除“免战牌”，重置退避状态。
                resetBackoff(entityType, entityId);
            } catch (InterruptedException e) {
                // 如果线程被中断 (通常是JVM关闭或人为干预)
                Thread.currentThread().interrupt();
                escalateBackoff(entityType, entityId); // 视为失败，升级惩罚
                for (String m : metrics) {
                    result.put(m, 0L);
                }
                return result;
            } finally {
                // 兜底：释放分布式锁
                if (locked) {
                    try {
                        lock.unlock();
                    } catch (Exception ignore) {
                        // 忽略释放锁时的异常 (如锁已过期或不是当前线程持有)
                    }
                }
            }
        } else {
            //不需要重建 快速读取路径 (Cache Hit)
            // 缓存数据正常，直接解析二进制数据。
            for (String metric : metrics) {
                Integer idx = CounterSchema.NAME_TO_IDX.get(metric);
                if (idx == null) {
                    continue; // 忽略未知指标
                }
                Integer off = idx * CounterSchema.FIELD_SIZE;
                long val = readInt32BE(raw, off);
                result.put(metric, val);
            }
        }
        return result;
    }
    /**
     * 批量获取实体计数
     * <p>
     * 设计思路：
     * 1. 牺牲精确性换性能：不做缓存重建（Rebuild），缓存未命中直接返回 0。
     * 2. 减少网络开销：使用 Redis Pipeline 将 N 次请求合并为 1 次。
     * 3. 减少序列化开销：直接操作二进制 byte[]，避免 JSON 解析。
     * @param entityType 实体类型（如 "video", "comment"）
     * @param entityIds  实体ID列表（如 ["1001", "1002", "1003"]）
     * @param metrics    需要查询的指标列表（如 ["like", "fav"]）
     * @return 结果映射：Map<实体ID, Map<指标名, 计数值>>
     */
    @Override
    public Map<String, Map<String, Long>> getCountsBatch(String entityType, List<String> entityIds, List<String> metrics) {
        // 1. 结果容器，使用 LinkedHashMap 保持输入顺序（方便前端按序渲染）
        Map<String, Map<String, Long>> out = new LinkedHashMap<>();
        // 2. 防御性编程：参数校验
        if (entityIds == null || entityIds.isEmpty() || metrics == null || metrics.isEmpty()) {
            return out;
        }
        // 3. 预生成所有 Redis Key
        // key 格式示例: "sds:video:1001", "sds:video:1002" ...
        List<String> keys = new ArrayList<>(entityIds.size());
        for (String eid : entityIds) {
            keys.add(CounterKeys.sdsKey(entityType, eid));
        }
        // 4. 【核心优化】Redis Pipeline 批量读取
        // 这里的 executePipelined 会拦截内部的 connection 调用，
        // 不会立即发送网络请求，而是攒在一起最后一次性发出。
        List<Object> raws = redis.executePipelined((RedisCallback<Object>) connection -> {
            for (String k : keys) {
                // 直接获取 byte[]，避免 String 解码开销
                connection.stringCommands().get(k.getBytes(StandardCharsets.UTF_8));
            }
            return null; // 回调内的返回值会被忽略，结果在 raws 列表里
        },RedisSerializer.byteArray());
        // 5. 计算预期的二进制数据长度
        // 比如定义了 3 个指标，每个指标 4 字节，那么预期长度必须是 12 字节。
        // 如果长度不对，说明 Schema 变了或者数据损坏。
        int expectedLen = CounterSchema.SCHEMA_LEN * CounterSchema.FIELD_SIZE;
        // 6. 遍历结果集，组装返回值
        for (int i = 0; i < entityIds.size(); i++) {
            String eid = entityIds.get(i);
            // 从 Pipeline 结果列表中取出对应的数据
            Object rawObj = i < raws.size() ? raws.get(i) : null;
            byte[] raw = (rawObj instanceof byte[]) ? (byte[]) rawObj : null;
            Map<String, Long> m = new LinkedHashMap<>();
            // 7. 校验数据完整性
            if (raw != null && raw.length == expectedLen) {
                // === 情况 A：缓存命中且数据有效 ===
                for (String name : metrics) {
                    // 查表获取指标对应的索引（例如 "like" -> 0, "fav" -> 1）
                    Integer idx = CounterSchema.NAME_TO_IDX.get(name);
                    if (idx == null) continue;
                    // 计算当前指标在raw字节数组中内存偏移量：index * 4
                    int off = idx * CounterSchema.FIELD_SIZE;
                    // 【二进制解析】从 byte[] 中直接读出 int32 值
                    long val = readInt32BE(raw, off);
                    m.put(name, val);
                }
            } else {
                // === 情况 B：缓存未命中(null) 或 数据损坏(length不对) ===
                // 这里的策略是：直接返回 0，不要抛异常，也不要触发耗时的重建逻辑。
                // 列表页并发高，如果这里做重建会引发 Redis 雪崩。
                for (String name : metrics) {
                    m.put(name, 0L);
                }
            }
            out.put(eid, m);
        }
        return out;
    }

/**
 * 检查用户是否已经点赞了指定类型的实体
 * @param entityType 实体类型，例如帖子、评论等
 * @param entityId 实体ID，对应实体的唯一标识
 * @param userId 用户ID
 * @return 如果用户已点赞返回true，否则返回false
 * @throws BusinessException 当参数为空时抛出业务异常
 */
    @Override
    public boolean isLiked(String entityType, String entityId, long userId) {
    // 检查参数是否为空，如果为空则抛出业务异常
        if (entityType == null || entityId == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST,"参数不能为空");
        }
    // 计算用户ID在位图中的分片位置
        long chunk = BitmapShard.chunkOf(userId);
    // 计算用户ID在位图中的偏移量
        long offset = BitmapShard.bitOf(userId);
    // 构建Redis中存储的键名
        String key = CounterKeys.bitmapKey("like", entityType, entityId, chunk);
    // 获取位图中指定偏移量的值（0或1）
        return getBit(key, offset);

    }



/**
 * 检查用户是否已收藏指定类型的实体
 *
 * @param entityType 实体类型，不能为null
 * @param entityId 实体ID，不能为null
 * @param userId 用户ID
 * @return 如果用户已收藏则返回true，否则返回false
 * @throws BusinessException 当参数为null时抛出业务异常
 */
    @Override
    public boolean isFaved(String entityType, String entityId, long userId) {
    // 检查参数是否为空，如果为空则抛出业务异常
        if (entityType == null || entityId == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST,"参数不能为空");
        }
    // 计算用户ID在位图中的分片位置
        long chunk = BitmapShard.chunkOf(userId);
    // 计算用户ID在位图中的偏移量
        long offset = BitmapShard.bitOf(userId);
    // 构造Redis位图的键
        String key = CounterKeys.bitmapKey("fav", entityType, entityId, chunk);
    // 获取指定位的值，返回true或false
        return getBit(key, offset);
    }
    @Override
    /**
     * 批量获取用户对多个实体的点赞状态
     * @param entityType 实体类型，如文章、评论等
     * @param entityIds 实体ID列表
     * @param userId 用户ID
     * @return 包含实体ID和对应点赞状态的Map
     */
    public Map<String, Boolean> getBatchIsLiked(String entityType, List<String> entityIds, long userId) {
        // 参数校验，确保输入参数不为空
        if (entityType == null || entityIds == null || entityIds.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST,"参数不能为空");
        }
        // 计算用户ID在位图中的分片位置
        long chunk = BitmapShard.chunkOf(userId);
        // 计算用户ID在位图中的偏移量
        long offset = BitmapShard.bitOf(userId);
        // 3. 使用 Pipeline 批量查询
        List<Object> results = redis.executePipelined(new RedisCallback<Object>() {
            @Override
            public Object doInRedis(RedisConnection connection) throws DataAccessException {
                for (String entityId : entityIds) {
                    // 构造每一个实体对应的 Redis Key
                    // 注意：这里要把 "like" 还是 "fav" 分清楚，你的方法名是 isLiked，但上面单条用的是 "fav"
                    // 假设这里是查点赞，那就是 "like"
                    String key = CounterKeys.bitmapKey("like", entityType, entityId, chunk);

                    // 发送 getBit 命令
                    connection.stringCommands().getBit(key.getBytes(), offset);
                }
                return null; // 在 Pipeline 中必须返回 null
            }
        });
        // 组装结果
        // results 里的顺序和 entityIds 的顺序是严格一一对应的
        Map<String, Boolean> resultMap = new HashMap<>(entityIds.size());
        for (int i = 0; i < entityIds.size(); i++) {
            String entityId = entityIds.get(i);
            Object res = results.get(i);
            // Redis 返回的 getBit 结果通常是 Boolean 或者 0/1，Spring Data Redis 会转为 Boolean
            boolean isLiked = res != null && (Boolean) res;
            resultMap.put(entityId, isLiked);
        }
        return resultMap;
    }

/**
 * 批量获取用户是否收藏了指定类型的实体
 * @param entityType 实体类型
 * @param entityIds 实体ID列表
 * @param userId 用户ID
 * @return 包含实体ID和是否收藏的映射关系
 * @throws BusinessException 当参数为空时抛出
 */
    @Override
    public Map<String, Boolean> getBatchIsFaved(String entityType, List<String> entityIds, long userId) {
    // 检查参数合法性
        if (entityType == null || entityIds == null || entityIds.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST,"参数不能为空");
        }
        // 计算用户ID在位图中的分片位置
        long chunk = BitmapShard.chunkOf(userId);
        // 计算用户ID在位图中的偏移量
        long offset = BitmapShard.bitOf(userId);
        // 3. 使用 Pipeline 批量查询
        List<Object> results = redis.executePipelined(new RedisCallback<Object>() {
            @Override
            public Object doInRedis(RedisConnection connection) throws DataAccessException{
                for (String entityId : entityIds){
                    // 构造每一个实体对应的 Redis Key
                    // 注意：这里要把 "like" 还是 "fav" 分清楚，你的方法名是 isLiked，但上面单条用的是 "fav"
                    // 假设这里是查点赞，那就是 "like"
                    String key = CounterKeys.bitmapKey("fav", entityType, entityId, chunk);
                    // 发送 getBit 命令
                    connection.stringCommands().getBit(key.getBytes(), offset);
                }
                return null;
            }
        });
        // 组装结果
        // results 里的顺序和 entityIds 的顺序是严格一一对应的
        Map<String, Boolean> resultMap = new HashMap<>(entityIds.size());
        for (int i = 0; i < entityIds.size(); i++) {
            String entityId = entityIds.get(i);
            Object res = results.get(i);
            // Redis 返回的 getBit 结果通常是 Boolean 或者 0/1，Spring Data Redis 会转为 Boolean
            boolean isFaved = res != null && (Boolean) res;
            resultMap.put(entityId, isFaved);
        }
        return resultMap;
    }
}


