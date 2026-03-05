package com.xiaoce.zhiguang.cache.hotkey;

import com.xiaoce.zhiguang.cache.config.CacheProperties;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * HotKeyDetector
 * <p>
 * 热键探测器：工业级的高并发热点识别组件
 * @author 小策
 * @date 2026/2/7 10:52
 */
@Component
public class HotKeyDetector {
        // 定义热度等级：就像交通灯，绿色(NONE)到红色(HIGH)
        public enum Level { NONE, LOW, MEDIUM, HIGH }

        private final CacheProperties properties;

        /** * 核心存储：String(Key) -> int[](每个时间段的访问量)
         * 使用 ConcurrentHashMap 是为了保证在成千上万个线程同时访问时，内存数据不会崩坏
         */
        private final Map<String, int[]> counters = new ConcurrentHashMap<>();

        /** * 当前“指针”：指向现在正在计数的那个时间格
         * AtomicInteger 保证了在多线程切换格子时，不会出现“两个人都以为自己在改格子 1”的冲突
         */
        private final AtomicInteger current = new AtomicInteger(0);

        /** 总共有多少个时间格（比如：观察 60 秒，每 10 秒一格，就是 6 格） */
        private final int segments;

        public HotKeyDetector(CacheProperties properties) {
            this.properties = properties;
            int segSeconds = properties.getHotkey().getSegmentSeconds();
            int winSeconds = properties.getHotkey().getWindowSeconds();
            // 健壮性设计：防止除数为 0 导致的程序崩溃
            this.segments = Math.max(1, winSeconds / Math.max(1, segSeconds));
        }

        /**
         * 记录访问：每当有人访问一次这个 Key，就调用一次这个方法
         */
        public void record(String key) {
            // computeIfAbsent：如果这个 Key 是第一次出现，就给它初始化一个长度为 segments 的数组
            int[] arr = counters.computeIfAbsent(key, k -> new int[segments]);
            // 对应当前时间格子的计数 +1（注意：这里在高并发下会有微小的计数偏差，但在热点探测场景下，性能比绝对准确更重要）
            arr[current.get()]++;
        }

        /**
         * 计算热度：把所有时间格子的计数加起来，就是最近一段时间的总访问量
         */
        public int heat(String key) {
            int[] arr = counters.get(key);
            if (arr == null) return 0;
            int sum = 0;
            for (int v : arr) {
                sum += v;
            }
            return sum;
        }

        /**
         * 判定等级：根据总热度对照配置中的阈值，判断它属于哪个级别
         */
        public Level level(String key) {
            int h = heat(key);
            // 从高到底判断，体现了“保护优先”的思想
            if (h >= properties.getHotkey().getLevelHigh()) return Level.HIGH;
            if (h >= properties.getHotkey().getLevelMedium()) return Level.MEDIUM;
            if (h >= properties.getHotkey().getLevelLow()) return Level.LOW;
            return Level.NONE;
        }

        /**
         * 核心价值：动态延长热点数据的生命（TTL）
         * 逻辑：如果一个数据很热，我们就让它在缓存里多待一会儿，减少查数据库的次数
         */
        public int ttlForPublic(int baseTtlSeconds, String key) {
            Level l = level(key);
            return baseTtlSeconds + extendSeconds(l);
        }

    /**
     * 计算“我的发布”页面的动态 TTL：基准 TTL + 等级扩展秒数。
     * @param baseTtlSeconds 基准 TTL 秒数
     * @param key 缓存键
     * @return 动态 TTL 秒数
     */
    public int ttlForMine(int baseTtlSeconds, String key) {
        Level l = level(key);
        return baseTtlSeconds + extendSeconds(l);
    }

        /**
         * 计算需要额外奖励的“寿命”（秒）
         */
        private int extendSeconds(Level l) {
            return switch (l) {
                case HIGH -> properties.getHotkey().getExtendHighSeconds();
                case MEDIUM -> properties.getHotkey().getExtendMediumSeconds();
                case LOW -> properties.getHotkey().getExtendLowSeconds();
                default -> 0;
            };
        }

        /**
         * 关键定时任务：每隔一段时间（如 10 秒），就把指针指向下一个格
         * 并把下一个格子的旧数据清零（因为它已经过时了）
         */
        @Scheduled(fixedRateString = "${cache.hotkey.segment-seconds:10}000")
        public void rotate() {
            //  计算下一个格子的位置
            // 假设数组长度 segments = 10，当前是 0
            // 下一步变成 1，... 到 9 之后，(9+1)%10 = 0，回到原点
            int next = (current.get() + 1) % segments;
            current.set(next); // 移动指针
            for (int[] arr : counters.values()) {
                // 因为这是一个环，即将转过去的那个格子可能存着 10 秒前的旧数据，必须清零，准备迎接新的统计
                arr[next] = 0; // 清理即将使用的“新格”中的“老数据”
            }
        }

        /**
         * 手动清理：比如某个商品下架了，或者配置变了，需要手动重置热度
         */
        public void reset(String key) {
            int[] arr = counters.get(key);
            if (arr != null) Arrays.fill(arr, 0);
        }
    }

