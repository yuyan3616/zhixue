package com.xiaoce.zhiguang.knowpost.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.xiaoce.zhiguang.cache.hotkey.HotKeyDetector;
import com.xiaoce.zhiguang.common.utils.BeanCopyUtils;
import com.xiaoce.zhiguang.common.utils.CollectionUtil;
import com.xiaoce.zhiguang.counter.service.impl.CounterService;
import com.xiaoce.zhiguang.knowpost.domain.po.KnowPostFeedRow;
import com.xiaoce.zhiguang.knowpost.domain.po.KnowPosts;
import com.xiaoce.zhiguang.knowpost.domain.vo.FeedItemResponse;
import com.xiaoce.zhiguang.knowpost.domain.vo.FeedPageResponse;
import com.xiaoce.zhiguang.knowpost.manager.KnowPostManager;
import com.xiaoce.zhiguang.knowpost.mapper.KnowPostsMapper;
import com.xiaoce.zhiguang.knowpost.service.IKnowPostFeedService;
import com.xiaoce.zhiguang.user.domain.po.Users;
import com.xiaoce.zhiguang.user.service.IUserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * KnowPostFeedServiceImpl
 * <p>
 * 知文Feed流实现类
 *
 * @author 小策
 * @date 2026/2/7 10:09
 */
@Service
@Slf4j
public class KnowPostFeedServiceImpl extends ServiceImpl<KnowPostsMapper, KnowPosts>  implements IKnowPostFeedService {

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final CounterService counterService;
    private final Cache<String, FeedPageResponse> feedPublicCache;
    private final Cache<String, FeedPageResponse> feedMineCache;
    private final HotKeyDetector hotKey;
    private static final int LAYOUT_VER = 1;
    private final ConcurrentHashMap<String, Object> singleFlight = new ConcurrentHashMap<>();
    private final IUserService userService;
    private final KnowPostManager knowPostManager;

    /**
     * 构造函数：注入 Mapper、Redis、对象映射器、计数服务与本地缓存。
     * @param redis Redis 客户端
     * @param objectMapper JSON 序列化/反序列化器
     * @param counterService 点赞/收藏计数服务
     * @param feedPublicCache 首页公共 Feed 本地缓存
     * @param feedMineCache 我的发布 Feed 本地缓存
     * @param hotKey 热点 Key 检测器，用于动态延长 TTL
     */
    public KnowPostFeedServiceImpl(
            StringRedisTemplate redis,
            ObjectMapper objectMapper,
            CounterService counterService,
            @Qualifier("feedPublicCache") Cache<String, FeedPageResponse> feedPublicCache,
            @Qualifier("feedMineCache") Cache<String, FeedPageResponse> feedMineCache,
            HotKeyDetector hotKey,
            IUserService userService,
            KnowPostManager knowPostManager
            ) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.counterService = counterService;
        this.feedPublicCache = feedPublicCache;
        this.feedMineCache = feedMineCache;
        this.hotKey = hotKey;
        this.userService = userService;
        this.knowPostManager = knowPostManager;
    }
    /**
     * 生成公共 Feed 页面的缓存 Key（包含分页与布局版本）。
     * @param page 页码（1 起）
     * @param size 每页大小
     * @return Redis/Page 缓存的 Key
     */
    private String cacheKey(int page, int size) {
        return "feed:public:" + size + ":" + page + ":v" + LAYOUT_VER;
    }
    private void recordItemHotKey(String itemId) {
        // 使用内容 ID 作为热点统计 Key，而不是页面 Key 只计数
        String hotKeyId = "knowpost:" + itemId;
        hotKey.record(hotKeyId);
        int baseTtl = 60;
        int target = hotKey.ttlForPublic(baseTtl, hotKeyId);
        // 延长该内容的详情片段缓存 页面具体缓存的key
        String itemKey = "feed:item:" + itemId;
        Long itemTtl = redis.getExpire(itemKey);
        if (itemTtl < target) {
            redis.expire(itemKey, Duration.ofSeconds(target));
        }
    }
    /**
     * 叠加用户维度状态，将 liked/faved 根据用户计算覆盖到列表上。
     * 不改写底层缓存，避免不同用户状态互相污染。
     * @param base 基础列表（含计数）
     * @param uid 用户 ID（可空）
     * @return 叠加 liked/faved 的列表,根据当前页判断用户是否点赞，收藏
     */
    private List<FeedItemResponse> enrich(List<FeedItemResponse> base, Long uid) {
        if (CollectionUtil.isEmpty(base)) {
            return Collections.emptyList();
        }
    // 创建一个新的列表，用于存储处理后的 FeedItemResponse 对象
        ArrayList<FeedItemResponse> out = new ArrayList<>(base.size());
        // 获取所有知文id
        List<String> feedIds = base.stream().map(FeedItemResponse::id).collect(Collectors.toList());
        // 准备状态 Map (默认为空，防止 NPE)
        Map<String, Boolean> isLikedMap = Collections.emptyMap();
        Map<String, Boolean> isFavedMap = Collections.emptyMap();
        //只有用户登录了 (uid != null) 才去查状态！
        if (uid != null) {
            // 建议：CounterService 内部要处理好异常，如果报错返回空 Map 而不是 null
            isLikedMap = counterService.getBatchIsLiked("knowpost", feedIds, uid);
            isFavedMap = counterService.getBatchIsFaved("knowpost", feedIds, uid);
            // 防御性编程：万一 Service 真的返回了 null，将其修正为空 Map，防止下面 crash
            if (isLikedMap == null) isLikedMap = Collections.emptyMap();
            if (isFavedMap == null) isFavedMap = Collections.emptyMap();
        }
        // 遍历基础列表中的每个 FeedItemResponse 对象
        for (FeedItemResponse feed : base) {
            // 从 isLikedMap 中获取当前 FeedItemResponse 对象的 isLike 值，如果不存在则默认为 false
            boolean isLike = isLikedMap.getOrDefault(feed.id(), false);
            // 从 isFavedMap 中获取当前 FeedItemResponse 对象的 isFaved 值，如果不存在则默认为 false
            boolean isFaved = isFavedMap.getOrDefault(feed.id(), false);
            // 创建一个新的 FeedItemResponse 对象，包含原有属性和用户点赞、收藏状态
            // 创建一个新的 FeedItemResponse 对象，包含原有属性和用户点赞、收藏状态
            out.add(new FeedItemResponse(
                    feed.id(),          // 条目 ID
                    feed.title(),       // 标题
                    feed.description(), // 描述
                    feed.coverImage(),  // 封面图片
                    feed.tags(),        // 标签
                    feed.authorAvatar(),// 作者头像
                    feed.authorNickname(), // 作者昵称
                    feed.tagJson(),     // 标签 JSON
                    feed.likeCount(),   // 点赞数
                    feed.favoriteCount(), // 收藏数
                    isLike,             // 当前用户是否点赞
                    isFaved,            // 当前用户是否收藏
                    feed.isTop()        // 是否置顶
            ));
        }
    // 返回处理后的列表
        return out;
    }
/**
 * 从缓存中组装Feed页面响应数据
 * @param idsKey 存储ID列表的Redis键
 * @param hasMoreKey 存储是否有更多数据的标记的Redis键
 * @param page 当前页码
 * @param size 每页大小
 * @param uid 用户ID
 * @return 组装好的Feed页面响应数据，如果缓存中没有数据则返回null
 */
    private FeedPageResponse assembleFromCache(String idsKey, String hasMoreKey, int page, int size, Long uid) {
        // 先取 hasMore 标记
        String hasMoreStr = redis.opsForValue().get(hasMoreKey);
        // // 从Redis中获取指定范围内的ID列表
        List<String> idList = redis.opsForList().range(idsKey, 0, size - 1);
        // 如果 Redis 里明确写着 hasMore="0"，并且 idList 是空的。
        // 这说明：这是一个被我们特意标记的“空缓存页面”。
        // 动作：直接返回空对象，不要返回 null (返回 null 会触发数据库回源)。
        if ("0".equals(hasMoreStr) && (idList == null || idList.isEmpty())) {
            return new FeedPageResponse(new ArrayList<>(), page, size, false);
        }
        // 如果清单是空的，说明缓存过期了或者根本没生成过，直接返回 null。
        // 外层逻辑看到 null 后，会触发“回源”（去数据库查）。
        if (idList == null || idList.isEmpty()) {
            return null;
        }
        // 我们要根据 ID 列表，拼凑出每一篇文章的 Redis Key。
        // 比如 id="1001" -> key="feed:item:1001"
        List<String> itemKeys = new ArrayList<>(idList.size());
        for (String id : idList) {
            itemKeys.add("feed:item:" + id);
        }
        // 这里用 multiGet，相当于开了一辆大卡车，一次往返就把 10 个包裹都拉回来了。
        List<String> itemJsons = redis.opsForValue().multiGet(itemKeys);
        // 反序列化为对象列表
        List<FeedItemResponse> items = new ArrayList<>(idList.size());
    /**
    * 遍历ID列表，处理每个ID对应的JSON数据
    * 1. 从itemJsons列表中获取对应索引的JSON字符串，如果为null则直接返回null
    * 2. 使用objectMapper将JSON字符串转换为FeedItemResponse对象
    * 3. 将转换后的对象添加到items列表中
    */
        for (int i = 0; i < idList.size(); i++) {
    // 获取当前索引对应的JSON字符串，如果itemJsons为null或索引超出范围，则设为null
            String itemJson = (itemJsons != null && i < itemJsons.size()) ? itemJsons.get(i) : null;
    // 如果JSON字符串为null，直接返回null
            if (itemJson == null) {
                return null;
            }
            try {
        // 将JSON字符串转换为FeedItemResponse对象并添加到items列表
                FeedItemResponse item = objectMapper.readValue(itemJson, FeedItemResponse.class);
                items.add(item);
            } catch (JsonProcessingException e) {
        // JSON解析失败时返回null
                return null;
            }
        }
        // 提取所有项目的ID列表
        List<String> itemsIds = items.stream().map(FeedItemResponse::id).collect(Collectors.toList());
        // 批量获取每个项目的点赞和收藏数量
        Map<String, Map<String, Long>> batchCounts =
                counterService.getCountsBatch("knowpost", itemsIds, List.of("like", "fav"));
        // 3.3 【批量查询】用户状态（我是否点赞/收藏）
        Map<String, Boolean> batchLiked = new HashMap<>();
        Map<String, Boolean> batchFaved = new HashMap<>();
        // 如果用户ID不为null，则查询该用户对每个项目的点赞和收藏状态
        if (uid != null) {
             batchLiked = counterService.getBatchIsLiked("knowpost", itemsIds, uid);
            batchFaved = counterService.getBatchIsFaved("knowpost", itemsIds, uid);
        }
        // 创建结果列表，大小与ID列表相同
        List<FeedItemResponse> enriched = new ArrayList<>(idList.size());
        // 遍历处理后的项目列表
        for (FeedItemResponse base : items) {
        // 获取当前项目的点赞和收藏数量
            Map<String, Long> counts = batchCounts.getOrDefault(base.id(), Collections.emptyMap());
            long likeCount = counts.getOrDefault("like", 0L);
            long favCount = counts.getOrDefault("fav", 0L);
            // 获取当前项目的点赞和收藏状态
            Boolean isLike = batchLiked.getOrDefault(base.id(), false);
            Boolean isFav = batchFaved.getOrDefault(base.id(), false);
            // 重新组装FeedItemResponse对象，注入批量查询到的数据
            enriched.add(new FeedItemResponse(
                    base.id(),
                    base.title(),
                    base.description(),
                    base.coverImage(),
                    base.tags(),
                    base.authorAvatar(),
                    base.authorNickname(),
                    base.tagJson(),
                    likeCount,     // 注入批量查到的数据
                    favCount, // 注入批量查到的数据
                    isLike,         // 注入批量查到的状态
                    isFav,         // 注入批量查到的状态
                    base.isTop())
            );
        }
        // hasMore 优先使用软缓存值；若缺失，则以“满页”作为兜底判断
        boolean hasMore = hasMoreStr != null ? "1".equals(hasMoreStr) : (idList.size() == size);
        return new FeedPageResponse(enriched, page, size, hasMore);
    }
    /**
     * 将数据库行映射为响应条目。
     * 计数通过计数服务填充；liked/faved 按需计算；isTop 仅在个人列表返回计数。
     * 该方法填充likeCount和favCount，并按需填充isLike和isFav。
     * @param rows 查询结果行
     * @param userIdNullable 当前用户 ID（可空）
     * @param includeIsTop 是否在响应中包含 isTop
     * @return 条目列表
     */
    private List<FeedItemResponse> mapRowsToItems(List<KnowPostFeedRow> rows, Long userIdNullable, boolean includeIsTop) {
       if (rows == null || rows.isEmpty()) {
           return new ArrayList<>();
       }
       //优化性能，批量查询计数，用户对帖子的状态
        List<String> postIds = rows.stream().map(r -> String.valueOf(r.getId())).collect(Collectors.toList());
        Map<String, Map<String, Long>> batchCounts =
                counterService.getCountsBatch("knowpost", postIds, List.of("like", "fav"));
        Map<String, Boolean> batchLiked = new HashMap<>();
        Map<String, Boolean> batchFaved = new HashMap<>();
        if (userIdNullable != null) {
            batchLiked = counterService.getBatchIsLiked("knowpost", postIds, userIdNullable);
            batchFaved = counterService.getBatchIsFaved("knowpost", postIds, userIdNullable);
        }
        // 准备一个空箱子，容量和原材料数量一样大（避免扩容浪费性能）
        List<FeedItemResponse> items = new ArrayList<>(rows.size());
        for (KnowPostFeedRow row : rows) {
            // --- 数据清洗 ---
            String postIdStr = String.valueOf(row.getId());
            // 数据库里存的是 "java,spring,redis" 这种字符串
            // 前端要的是 ["java", "spring", "redis"] 这种数组
            List<String> tags = parseStringArray(row.getTags());
            // 图片同理，数据库存的是逗号分隔的字符串，要转成列表
            List<String> imgs = parseStringArray(row.getImgUrls());
            // 封面图逻辑：如果有图，取第一张；没图就是 null
            String cover = imgs.isEmpty() ? null : imgs.getFirst();
            Map<String, Long> count = batchCounts.getOrDefault(row.getId().toString(), Collections.emptyMap());
            long likeCount = count.getOrDefault("like", 0L);
            long favCount = count.getOrDefault("fav", 0L);
            Boolean isLike = batchLiked.getOrDefault(row.getId().toString(), false);
            Boolean isFav = batchFaved.getOrDefault(row.getId().toString(), false);
            Boolean isTop = includeIsTop ? row.getIsTop() : null;
            // --- 组装对象 ---
            items.add(new FeedItemResponse(
                    postIdStr,
                    row.getTitle(),
                    row.getDescription(),
                    cover,
                    tags,
                    row.getAuthorAvatar(),
                    row.getAuthorNickname(),
                    row.getAuthorTagJson(),
                    likeCount,
                    favCount,
                    isLike,
                    isFav,
                    isTop
            ));
        }
        return items;
    }

/**
 * 解析JSON字符串为字符串列表
 * @param json 需要解析的JSON格式字符串
 * @return 解析后的字符串列表，如果解析失败或输入为空则返回空列表
 */
    private List<String> parseStringArray(String json) {
    // 检查输入是否为null或空白字符串
        if (json == null || json.isBlank()){
        // 返回空列表
            return Collections.emptyList();
        }
        try {
            // new TypeReference<List<String>>() {}它强行把 List<String> 这个泛型信息保留了下来，
            // 递给了 Jackson，让它知道：“嘿，别光给我一个 List，我要的是装着 String 的 List！
           return objectMapper.readValue(json, new TypeReference<List<String>>() {});
        } catch (JsonProcessingException e) {
        // 如果解析过程中发生异常，返回空列表
            return Collections.emptyList();
        }
    }
    /**
     * 缓存写入核心方法
     * 作用：将数据库查到的数据，拆解成“清单”、“信号灯”、“详情”、“索引”四份，存入 Redis。
     * @param pageKey   当前页面的 Key (如 feed:ids:10:46000:1)
     * @param idsKey    ID 清单 Key
     * @param hasMoreKey 是否有下一页的标记 Key
     * @param size      分页大小
     * @param rows      数据库查出来的原始行（用于提取 ID）
     * @param items     处理好的详情对象（用于存 JSON）
     * @param hasMore   数据库告诉我们后面还有没有数据
     * @param frTtl     缓存过期时间 (Time To Live)
     */
    private void writeCaches(String pageKey, String idsKey, String hasMoreKey, int size, List<KnowPostFeedRow> rows,
                             List<FeedItemResponse> items, boolean hasMore, Duration frTtl) {
        if (rows == null || rows.isEmpty()) {
            // 写入 hasMore = "0" (明确告诉读缓存逻辑：这里是尽头，别查库了)
            // TTL 是外面传进来的，空结果通常传 30秒 左右，不要太长。
            redis.opsForValue().set(hasMoreKey, "0", frTtl);
            return;
        }

        List<String> idVals = new ArrayList<>();
        for (KnowPostFeedRow row : rows) {
            idVals.add(String.valueOf(row.getId()));
        }
        if (CollectionUtil.isEmpty(idVals)){
            return;
        }
        // 计算当前小时的时间槽（用于索引）
        long hourSlot = System.currentTimeMillis() / 3600000L;
        // 计算 Jitter 随机时间（提取到循环外）
        long randomJitter = ThreadLocalRandom.current().nextInt(11);
        // 所有的 redis 操作不会立即执行，而是先放入队列，最后一次性打包发给 Redis Server。
        redis.executePipelined((RedisCallback<Object>) connection -> {
            // 1. 存 ID 清单。
            // 注意：这里需要将 String 转为 byte[]，因为是底层 Connection 操作
            byte[][] idBytes = idVals.stream().map(String::getBytes).toArray(byte[][]::new);
            connection.listCommands().lPush(idsKey.getBytes(), idBytes);
            connection.keyCommands().expire(idsKey.getBytes(), frTtl.getSeconds());

            // 2. 存 HasMore 标记 setEx (SET with Expire)：是给 字符串（String） 赋值，还是个独生子（只能存一个值）。
            String hasMoreVal = (idVals.size() == size && hasMore) ? "1" : "0";
            long hasMoreTtl = (idVals.size() == size && hasMore) ? (10 + randomJitter) : 10;
            connection.stringCommands().setEx(hasMoreKey.getBytes(), hasMoreTtl, hasMoreVal.getBytes());

            // 3. 存页面总索引 sAdd (Set Add)：是给 集合（Set） 添加元素，是个大家庭（能存很多不重复的值）。
            // 把当前生成的 pageKey 记在一个 Set 里。
            // 作用：如果未来需要“一键清空所有信息流缓存”，直接遍历这个 Set 删除即可。
            connection.setCommands().sAdd("feed:public:pages".getBytes(), pageKey.getBytes());
            // 4. 循环写入“详情”和“反向索引”
            for (FeedItemResponse item : items) {
                try {
                    // A. 反向索引 Key
                    String idxKey = "feed:public:index:" + item.id() + ":" + hourSlot;
                    connection.setCommands().sAdd(idxKey.getBytes(), pageKey.getBytes());
                    connection.keyCommands().expire(idxKey.getBytes(), frTtl.getSeconds());
                    // B. 详情 Key
                    String itemKey = "feed:item:" + item.id();
                    byte[] bytes = objectMapper.writeValueAsBytes(item);
                    connection.stringCommands().setEx(itemKey.getBytes(), frTtl.getSeconds(), bytes);
                }catch (Exception e){
                    // 序列化失败时不中断整个 Pipeline，只跳过这一条
                    log.error("缓存序列化失败 item={}", item.id(), e);
                }
            }
            return null;
        });
    }

    private String myCacheKey(long userId, int page, int size) {
        return "feed:mine:" + userId + ":" + size + ":" + page;
    }
/**
 * 根据热点key策略可能延长TTL时间
 * @param key 需要检查的Redis键
 */
    private void maybeExtendTtlMine(String key) {
        // 设置基础TTL时间为30秒
        int baseTtl = 30;
        // 根据热点key策略计算目标TTL时间
        int target = hotKey.ttlForMine(baseTtl, key);
        // 获取当前键的TTL时间
        Long currentTtl = redis.getExpire(key);
        // 如果当前TTL小于目标TTL，则更新TTL
        if (currentTtl < target) {
            redis.expire(key, Duration.ofSeconds(target));
        }
    }

    /**
         * 获取公开的首页 Feed（按发布时间倒序，不受置顶影响）。
         * 采用三级缓存：本地 Caffeine、Redis 页面缓存、Redis 片段缓存（ids/item/count）。
         * @param page 页码（≥1）
         * @param size 每页数量（1~50）
         * @param currentUserIdNullable 当前用户 ID（为空表示匿名）
         * @return 带分页信息的 Feed 列表（liked/faved 为用户维度）
         */
    @Override
    public FeedPageResponse getPublicFeed(int page, int size, Long currentUserIdNullable) {
        int safeSize = Math.min(Math.max(size, 1), 50);
        int safePage = Math.max(page, 1);
        // 这个 localPageKey 是本地缓存的页面 Key（非 Redis）
        String localPageKey = cacheKey(safePage, safeSize);
        // 按小时分片的片段缓存键：降低跨小时内容更新导致的大面积失效风险
        // 将分页维度（size/page）与时间维度（hourSlot）组合，避免热门页在整站失效时同时回源
        long hourSlot = System.currentTimeMillis() / 3600000L;
        String idsKey = "feed:public:ids:" + safeSize + ":" + hourSlot + ":" + safePage;
        //用来判断当前是否是最后一页，后面是否还有数据
        String hasMoreKey = "feed:public:ids:" + safeSize + ":" + hourSlot + ":" + safePage + ":hasMore";
        FeedPageResponse local = feedPublicCache.getIfPresent(localPageKey);
        if(local != null && local.items() != null){
            // 对返回列表中的每个条目进行热度统计，并根据统计热度，进行延长ttl
            for (FeedItemResponse item : local.items()) {
                recordItemHotKey(item.id());
            }
            log.info("feed.public source=local localPageKey={} page={} size={}", localPageKey, safePage, safeSize);
            List<FeedItemResponse> enrichedLocal = enrich(local.items(), currentUserIdNullable);
            return new FeedPageResponse(enrichedLocal, safePage, safeSize, local.hasMore());
        }
        // L2: 二级缓存，Redis 片段缓存，组装
        FeedPageResponse fromCache = assembleFromCache(idsKey, hasMoreKey, safePage, safeSize, currentUserIdNullable);
        if (fromCache != null) {
            feedPublicCache.put(localPageKey, fromCache);
            // 对返回列表中的每个条目进行热度统计,并延长缓存时间
            if (fromCache.items() != null) {
                for (FeedItemResponse item : fromCache.items()) {
                    recordItemHotKey(item.id());
                }
            }
            log.info("feed.public source=3tier localPageKey={} page={} size={}", localPageKey, safePage, safeSize);
            return fromCache;
        }
        // 当上述两级缓存都没有数据，说明需要回源查数据库
        // 为了防止高并发下（例如 1000 个请求同时访问同一页）
        // 所有请求同时打到数据库（造成 缓存击穿 ），这里使用了锁
        // 单航班机制：以 idsKey 作为“航班号”
        // 并发下同一页只允许一个请求回源数据库，其余在锁内优先重查缓存，避免击穿惊群
        Object lock = singleFlight.computeIfAbsent(idsKey, k -> new Object());
        try {
            synchronized (lock){
                // 双重检查，防止缓存被其他线程提前更新
                // L2: 二级缓存，Redis 片段缓存，组装
                FeedPageResponse again = assembleFromCache(idsKey, hasMoreKey, safePage, safeSize, currentUserIdNullable);
                if (again != null) {
                    feedPublicCache.put(localPageKey, again);
                    // 对返回列表中的每个条目进行热度统计,并延长缓存时间
                    if (again.items() != null) {
                        for (FeedItemResponse item : again.items()) {
                            recordItemHotKey(item.id());
                        }
                    }
                    log.info("feed.public source=3tier localPageKey={} page={} size={}", localPageKey, safePage, safeSize);
                    return again;
                }
                // 数据库回源：读取 size+1 以判断是否有下一页，后裁剪为当前页
                int offset = (safeSize * (safePage - 1));
                //知文信息
                List<KnowPosts> knowPosts = lambdaQuery().eq(KnowPosts::getStatus, "published")
                        .eq(KnowPosts::getVisible, "public")
                        .orderByDesc(KnowPosts::getPublishTime)
                        .last("limit " + (safeSize + 1) + " offset " + offset)
                        .list();
                boolean hasMore = knowPosts.size() > safeSize;
                if (hasMore){
                    knowPosts = knowPosts.subList(0,safeSize);
                }
                //如果查询出来的知文信息为空，缓存空值
                // 如果 knowPosts 为空（比如用户翻到了第 10000 页），如果不缓存空结果，
                // 下次请求还会打到数据库（缓存穿透）。
                // 建议：即使为空，也调用 writeCaches 写入一个空列表，TTL 设置短一点（如 30秒）。
                if (CollectionUtil.isEmpty(knowPosts)){
                    writeCaches(localPageKey, idsKey, hasMoreKey, safeSize,
                            Collections.emptyList(), // rows 为空
                            Collections.emptyList(), // items 为空
                            false,                   // hasMore 为 false
                            Duration.ofSeconds(30)); // TTL 短一点 (30秒)
                    return new FeedPageResponse(Collections.emptyList(), safePage, safeSize, false);
                }
                //用户信息，为后续做填充做准备
                Stream<Long> userId = knowPosts.stream().map(KnowPosts::getCreatorId);
                List<Users> users = userService.listByIds(userId.collect(Collectors.toList()));
                Map<Long, Users> userMap = users.stream().collect(Collectors.toMap(Users::getId, user -> user));
                // 构建基础列表（计数已填充），liked/faved 置为 null 以免污染用户维度缓存
                List<KnowPostFeedRow> rows = new ArrayList<>();

            //遍历知识帖子列表，为每个帖子创建一个KnowPostFeedRow对象，并设置作者相关信息
            //从userMap中获取作者信息，如果找不到作者则设置默认的错误信息
            //knowPosts 知识帖子列表，包含帖子基本信息
            // 用户ID到用户信息的映射表，用于快速查找作者信息
            //rows 用于存储处理后的KnowPostFeedRow对象的列表
                for (KnowPosts knowPost : knowPosts) { // 遍历知识帖子列表
                // 使用BeanCopyUtils将knowPost对象复制为KnowPostFeedRow对象
                    KnowPostFeedRow row = BeanCopyUtils.copy(knowPost, KnowPostFeedRow.class);
                    // 获取帖子创建者的ID
                    Long uid = knowPost.getCreatorId();
                    // 从用户映射表中获取用户信息
                    Users user = userMap.get(uid);
                    // 如果用户信息存在* @param
                    if (user!= null) {
                         // 设置作者头像
                        row.setAuthorAvatar(user.getAvatar());
                        // 设置作者昵称
                        row.setAuthorNickname(user.getNickname());
                        // 设置作者标签JSON
                        row.setAuthorTagJson(user.getTagsJson());
                    }else {
                        // 如果用户信息不存在
                        // 设置默认空头像
                        row.setAuthorAvatar(" ");
                        // 设置错误提示的作者昵称
                        row.setAuthorNickname("出错了！！未知用户！！");
                        row.setAuthorTagJson("出错了！！");
                    }
                    // 将处理后的行添加到结果列表中
                    rows.add(row);
                }
                List<FeedItemResponse> items = mapRowsToItems(rows, null, false);
                FeedPageResponse response = new FeedPageResponse(items, safePage, safeSize, hasMore);
                // 片段缓存（ids/item/count）TTL 更长并加入随机抖动，降低同一时刻大量过期
                int baseTtl = 60;
                int jitter = ThreadLocalRandom.current().nextInt(30);
                Duration frTtl = Duration.ofSeconds(baseTtl + jitter);
                // 写入片段缓存与本地缓存
                writeCaches(localPageKey, idsKey, hasMoreKey, safeSize, rows, items, hasMore, frTtl);
                feedPublicCache.put(localPageKey, response);
                // 返回时覆盖用户维度状态，不写回缓存
                List<FeedItemResponse> enriched = enrich(items, currentUserIdNullable);
                log.info("feed.public source=db localPageKey={} page={} size={} hasMore={}", localPageKey, safePage, safeSize, hasMore);
                // 释放单航班锁，允许后续请求正常进入
                singleFlight.remove(idsKey);
                return new FeedPageResponse(enriched, safePage, safeSize, hasMore);
            }
        } finally {
            // 保底方案，释放单航班锁，允许后续请求正常进入
            singleFlight.remove(idsKey);
        }
    }
    /**
     * 获取当前用户自己发布的知文列表（按发布时间倒序）。
     * 缓存策略：本地 Caffeine + Redis 页面缓存（TTL 更短）。
     * 返回的每条目包含 isTop 字段以表示是否置顶。
     * @param userId 当前用户 ID
     * @param page 页码（≥1）
     * @param size 每页数量（1~50）
     * @return 带分页信息的个人发布列表
     */
    @Override
    public FeedPageResponse getMyPublished(long userId, int page, int size) {
        // 参数校验：确保 size 在 1~50 范围内，page ≥ 1
        int safeSize = Math.min(Math.max(size, 1), 50);
        int safePage = Math.max(page, 1);
        // 生成缓存 key
        String key = myCacheKey(userId, safePage, safeSize);
        // 1. 从本地缓存去取
        FeedPageResponse local = feedMineCache.getIfPresent(key);
        if (local != null) {
            hotKey.record(key);
            maybeExtendTtlMine(key);
            log.info("feed.mine source=local key={} page={} size={} user={}", key, safePage, safeSize, userId);
            return local;
        }
        //2. 本地缓存没有，则去redis中去取
        String cache = redis.opsForValue().get(key);
        if (cache != null){
            try {
                //为什么这里填充点赞数，收藏数等等。那是因为个人流缓存是私有的，所以直接在查库转换时就把状态填好并缓存起来了
                FeedPageResponse cacheRes = objectMapper.readValue(cache, FeedPageResponse.class);
                boolean hasCounts = cacheRes.items() !=null && cacheRes.items().stream()
                        .allMatch(item -> item.liked() !=null && item.faved() != null);
                //如果数据没问题，需要写入本地缓存
                if (hasCounts){
                    feedMineCache.put(key, cacheRes);
                    hotKey.record(key);
                    maybeExtendTtlMine(key);
                    log.info("feed.mine source=page key={} page={} size={} user={}", key, safePage, safeSize, userId);
                   // 前面缓存中存了点赞数等数据，为什么这里又要填充数据,原因如下：
                    //在条件允许的情况下，我们尽量调用 enrich 用最新数据覆盖旧数据，给用户最好的体验。
                    List<FeedItemResponse> enriched = enrich(cacheRes.items(), userId);
                    return new FeedPageResponse(enriched, safePage, safeSize, cacheRes.hasMore());
                }
            } catch (JsonProcessingException ignore) {
                log.warn("个人流缓存解析失败，触发回源 key={} ", key, ignore);
            }
        }
        //3. 本地缓存和redis缓存都没有，则需要进行数据库中查询
        // 数据库回源：读取 size+1 以判断是否有下一页，后裁剪为当前页
        int offset = (safeSize * (safePage - 1));
        //知文信息
        List<KnowPosts> knowPosts = lambdaQuery().eq(KnowPosts::getStatus, "published")
                .eq(KnowPosts::getCreatorId, userId)
                .eq(KnowPosts::getVisible, "public")
                .orderByDesc(KnowPosts::getPublishTime)
                .last("limit " + (safeSize + 1) + " offset " + offset)
                .list();
        // 判断是否是最后一页
        boolean hasMore = knowPosts.size() > safeSize;
        if (hasMore){
            knowPosts = knowPosts.subList(0,safeSize);
        }
        //如果查询出来的知文信息为空，缓存空值
        // 如果 knowPosts 为空（比如用户翻到了第 10000 页），如果不缓存空结果，
        // 下次请求还会打到数据库（缓存穿透）。
        if (CollectionUtil.isEmpty(knowPosts)){
            FeedPageResponse emptyResp = new FeedPageResponse(Collections.emptyList(), safePage, safeSize, false);
            try {
                // 序列化成 JSON
                String emptyJson = objectMapper.writeValueAsString(emptyResp);
                // 入 Redis 【关键点：TTL 要短！】
                // 设置 30秒 过期。防止用户一会儿发了新帖，结果被这个“空缓存”挡住看不见。
                // key 是你在前面定义的：String key = myCacheKey(userId, safePage, safeSize);
                redis.opsForValue().set(key, emptyJson, Duration.ofSeconds(30));
                // 同步写入本地缓存 (Caffeine)
                feedMineCache.put(key, emptyResp);
            } catch (Exception e) {
                log.error("缓存空值序列化失败 key={}", key, e);
            }
            // 直接返回！
            // 后面查用户信息的逻辑不需要跑了，省一次数据库查询。
            return emptyResp;
        }
        //用户信息，为后续做填充做准备
        Users user = userService.getBaseMapper().selectById(userId);
        List<KnowPostFeedRow> rows = new ArrayList<>();
        for (KnowPosts knowPost : knowPosts) {
            KnowPostFeedRow row = BeanCopyUtils.copy(knowPost, KnowPostFeedRow.class);
            row.setTags(user == null ? "[]" : user.getTagsJson());
            row.setAuthorAvatar(user == null ? " " : user.getAvatar());
            row.setAuthorNickname(user == null ? "出错了！！" : user.getNickname());
            rows.add(row);
        }
        List<FeedItemResponse> items = mapRowsToItems(rows, userId, true);
        FeedPageResponse resp = new FeedPageResponse(items, safePage, safeSize, hasMore);
        // 数据库数据写入缓存
        try {
            String json = objectMapper.writeValueAsString(resp);
            int baseTtl = 30;
            int jitter = ThreadLocalRandom.current().nextInt(20);
            redis.opsForValue().set(key, json, Duration.ofSeconds(baseTtl + jitter));
            feedMineCache.put(key, resp);
            hotKey.record(key);
        }catch (Exception e){
            log.error("序列化失败 key={}", key, e);

        }
        log.info("feed.mine source=db key={} page={} size={} user={} hasMore={}", key, safePage, safeSize, userId, hasMore);
        return resp;
    }


}
