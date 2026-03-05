package com.xiaoce.zhiguang.knowpost.listener;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.xiaoce.zhiguang.counter.event.CounterEvent;
import com.xiaoce.zhiguang.counter.service.impl.UserCounterService;
import com.xiaoce.zhiguang.knowpost.domain.po.KnowPosts;
import com.xiaoce.zhiguang.knowpost.domain.vo.FeedItemResponse;
import com.xiaoce.zhiguang.knowpost.domain.vo.FeedPageResponse;
import com.xiaoce.zhiguang.knowpost.mapper.KnowPostsMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * FeedCacheInvalidationListener
 * <p>
 * Feed 页面缓存失效与计数旁路更新监听器。
 * <p>职责：</p>
 * - 监听点赞/收藏等计数事件（仅处理实体类型为 "knowpost"）；
 * - 根据“页面反向索引”（`feed:public:index:{eid}:{hour}`）定位受影响页面，
 *   同步更新本地 Caffeine 缓存与 Redis 页面 JSON（保持 TTL 不变）；
 * - 同步创作者收到的点赞/收藏用户维度计数（UserCounterService）。
 * <p>设计要点：</p>
 * - preserveUserFlags=true 时仅更新本地缓存并保留用户态标志 liked/faved，
 *   写回 Redis 页面 JSON 时不携带用户态标志，避免污染共享缓存；
 * - 页面 JSON 写回前读取并沿用剩余 TTL，防止覆盖过期策略；
 * - 反向索引按小时维护，监听器会同时覆盖当前与上一个小时段的页面键。
 * @author 小策
 * @date 2026/2/6 17:02
 */
@Component
public class FeedCacheInvalidationListener {
        // 【工具箱】
        // 1. 本地缓存（Caffeine）：存取速度最快，放在应用内存里。
        private final Cache<String, FeedPageResponse> feedPublicCache;
        // 2. 远程缓存（Redis）：所有服务器共享的中央仓库。
        private final StringRedisTemplate redis;
        // 3. 翻译官（Jackson）：负责把 JSON 字符串转成 Java 对象，或者转回去。
        private final ObjectMapper objectMapper;
        // 4. 用户计数服务：负责更新“张三总共收到了多少个赞”。
        private final UserCounterService userCounterService;
        // 5. 数据库查询：用来查帖子的作者是谁。
        private final KnowPostsMapper knowPostMapper;

        // 构造函数：把上面的工具都注入进来
        // Qualifier:即便有再多同类型的缓存，Spring 也能精准地把对应的那个“喂”给你的字段。
        public FeedCacheInvalidationListener(@Qualifier("feedPublicCache") Cache<String, FeedPageResponse> feedPublicCache,
                                             StringRedisTemplate redis,
                                             ObjectMapper objectMapper,
                                             UserCounterService userCounterService,
                                              KnowPostsMapper knowPostMapper) {
            this.feedPublicCache = feedPublicCache;
            this.redis = redis;
            this.objectMapper = objectMapper;
            this.userCounterService = userCounterService;
            this.knowPostMapper = knowPostMapper;
        }

        /**
         * 【核心工作入口】监听计数变化事件
         * 当系统的任何地方发出 "CounterEvent" 广播时，这个方法会被触发。
         */
        @EventListener
        public void onCounterChanged(CounterEvent event) {
            // 1. 【过滤杂音】
            // 我们只关心“帖子(knowpost)”的变化。如果是“关注用户”或者“浏览量”，这里不管。
            if (!"knowpost".equals(event.getEntityType())) {
                return;
            }

            String metric = event.getMetric(); // 是点赞(like)？还是收藏(fav)？

            // 2. 【再次过滤】只处理点赞和收藏，因为这两个需要在列表页实时展示数字。
            if ("like".equals(metric) || "fav".equals(metric)) {
                String eid = event.getEntityId(); // 帖子 ID
                int delta = event.getDelta();     // 变化量（+1 或 -1）

                // 3. 【更新作者的个人总数据】
                // 比如：帖子是张三写的，张三的“获赞总数”要 +1。
                try {
                    // 查一下这个帖子是谁写的
                    KnowPosts post = knowPostMapper.selectById(Long.valueOf(eid));
                    if (post != null && post.getCreatorId() != null) {
                        long owner = post.getCreatorId();
                        if ("like".equals(metric)) {
                            userCounterService.incrementLikesReceived(owner, delta);
                        }
                        if ("fav".equals(metric)) {
                            userCounterService.incrementFavsReceived(owner, delta);
                        }
                    }
                } catch (Exception ignored) {
                    // 容错：如果这一步挂了（比如数据库闪断），不要影响后面更新缓存的主逻辑，吞掉异常。
                }

                // ==========================================================
                // 重点来了！下面开始利用“反向索引”找缓存
                // ==========================================================

                // 4. 【定位时间段】
                // 我们的反向索引是按小时存储的。
                // 比如 key 是 "feed:index:帖子ID:2026020612" (第12个小时的索引)
                long hourSlot = System.currentTimeMillis() / 3600000L;
                Set<String> keys = new LinkedHashSet<>();

                // 5. 【查反向索引 - 当前小时】
                // 问 Redis：“在这个小时生成的 Feed 流里，有哪些页面包含了这篇帖子？”
                // 结果可能是一堆 Key，例如 ["feed:page:userA:1", "feed:page:public:5"]
                Set<String> cur = redis.opsForSet().members("feed:public:index:" + eid + ":" + hourSlot);
                if (cur != null) {
                    keys.addAll(cur);
                }

                // 6. 【查反向索引 - 上个小时】
                // 为什么要查上个小时？因为用户可能还没刷新，正在看 50 分钟前生成的旧页面。
                // 为了防止漏网之鱼，我们要把上一个时间段的页面也找出来更新。
                Set<String> prev = redis.opsForSet().members("feed:public:index:" + eid + ":" + (hourSlot - 1));
                if (prev != null) {
                    keys.addAll(prev);
                }

                // 如果两个时间段都没找到引用这篇帖子的页面，说明这篇帖子太冷门或者太老了，缓存里没有它。
                // 直接下班（return）。
                if (keys.isEmpty()) {
                    return;
                }

                // 7. 【循环修复】遍历找到的每一个缓存页面 Key，开始改数字
                for (String key : keys) {

                    // --- A. 修复本地内存 (Caffeine) ---
                    FeedPageResponse local = feedPublicCache.getIfPresent(key);
                    if (local != null) {
                        // 关键点：preserveUserFlags = true
                        // 本地缓存是用来给特定用户快速读取的，所以要保留 "liked=true" 这种红色心形状态。
                        FeedPageResponse updatedLocal = adjustPageCounts(local, eid, metric, delta, true);
                        feedPublicCache.put(key, updatedLocal);
                    }

                    // --- B. 修复远程缓存 (Redis) ---
                    // Redis 里的数据是公共的，所有人共用一份。
                    String cached = redis.opsForValue().get(key);
                    if (cached != null) {
                        try {
                            // 1. 把 JSON 字符串反序列化成 Java 对象
                            FeedPageResponse resp = objectMapper.readValue(cached, FeedPageResponse.class);

                            // 2. 修改对象里的数字
                            // 关键点：preserveUserFlags = false
                            // 写入 Redis 公共缓存时，必须把 "liked" 状态抹除（设为 null）。
                            // 否则：用户 A 点赞了，Redis 记住了 liked=true；用户 B 读这份缓存时，也会看到红心，以为自己点赞了。
                            FeedPageResponse updated = adjustPageCounts(resp, eid, metric, delta, false);

                            // 3. 写回 Redis（注意：这里有防止 TTL 重置的逻辑）
                            writePageJsonKeepingTtl(key, updated);
                        } catch (Exception ignored) {}
                    } else {
                        // 坑位清理：
                        // 如果发现 Redis 里其实已经没有这个页面了（可能刚好过期了），
                        // 那就在反向索引里把这个废弃的 Key 删掉，免得下次还来空跑一次。
                        redis.opsForSet().remove("feed:public:index:" + eid + ":" + hourSlot, key);
                    }
                }
            }
        }

        /**
         * 【精细化手术】修改页面里某一条帖子的点赞数
         * * @param page 整个页面数据（包含 10 条帖子）
         * @param eid 要修改的那条帖子 ID
         * @param preserveUserFlags 是否保留“我已点赞”这种个人状态？
         * 本地缓存选 true，Redis 公共缓存选 false。
         */
        private FeedPageResponse adjustPageCounts(FeedPageResponse page, String eid, String metric, int delta, boolean preserveUserFlags) {
            List<FeedItemResponse> items = new ArrayList<>(page.items().size());

            // 遍历这页的每一条帖子
            for (FeedItemResponse it : page.items()) {
                // 找到了目标帖子！
                if (eid.equals(it.id())) {
                    Long like = it.likeCount();
                    Long fav = it.favoriteCount();

                    // 数学计算：防止减成负数（Math.max(0L, ...)）
                    if ("like".equals(metric)) {
                        like = Math.max(0L, (like == null ? 0L : like) + delta);
                    }
                    if ("fav".equals(metric)) {
                        fav = Math.max(0L, (fav == null ? 0L : fav) + delta);
                    }

                    // 状态处理：
                    // 如果 preserveUserFlags 是 false，强制把 liked/faved 设为 null。
                    // 这样前端拿到数据后，会根据用户自己的实时状态去判断，而不是盲目相信缓存。
                    Boolean liked = preserveUserFlags ? it.liked() : null;
                    Boolean faved = preserveUserFlags ? it.faved() : null;

                    // 重新构建一个新的帖子对象（因为 Java 的 Record 或某些对象是不可变的）
                    it = new FeedItemResponse(
                            it.id(), it.title(), it.description(), it.coverImage(), it.tags(),
                            it.authorAvatar(), it.authorNickname(), it.tagJson(),
                            like, // 新的点赞数
                            fav,  // 新的收藏数
                            liked, // 新的状态
                            faved,
                            it.isTop()
                    );
                }
                items.add(it);
            }

            // 返回修改后的新页面
            return new FeedPageResponse(items, page.page(), page.size(), page.hasMore());
        }

        /**
         * 【安全写入】写回 Redis 并保持原来的过期时间
         * * 为什么要写这个方法？
         * Redis 的默认 SET 命令会把 key 的过期时间（TTL）清除，变成永久有效。
         * 这会导致缓存里的旧数据永远不消失，这是个大 Bug。
         * 所以我们必须：先查剩余寿命，再写入数据并把寿命设回去。
         */
        private void writePageJsonKeepingTtl(String key, FeedPageResponse page) {
            try {
                String json = objectMapper.writeValueAsString(page);
                // 1. 查：这个 Key 还能活多久？
                long ttl = redis.getExpire(key);

                if (ttl > 0) {
                    // 2. 写：带上剩余寿命写入
                    redis.opsForValue().set(key, json, java.time.Duration.ofSeconds(ttl));
                } else {
                    // 如果本来就是永久的或者查不到 TTL，就直接写
                    redis.opsForValue().set(key, json);
                }
            } catch (Exception ignored) {}
        }
}

