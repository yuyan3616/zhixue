package com.xiaoce.zhiguang.relation.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.xiaoce.zhiguang.common.utils.CollectionUtil;
import com.xiaoce.zhiguang.counter.schema.UserCounterSchema;
import com.xiaoce.zhiguang.counter.service.IUserCounterService;
import com.xiaoce.zhiguang.counter.service.impl.UserCounterAsyncService;
import com.xiaoce.zhiguang.relation.Enum.FollowingStatus;
import com.xiaoce.zhiguang.relation.domain.po.Following;
import com.xiaoce.zhiguang.relation.domain.po.Outbox;
import com.xiaoce.zhiguang.relation.event.RelationEvent;
import com.xiaoce.zhiguang.relation.mapper.FollowerMapper;
import com.xiaoce.zhiguang.relation.mapper.FollowingMapper;
import com.xiaoce.zhiguang.relation.mapper.OutboxMapper;
import com.xiaoce.zhiguang.relation.service.IRelationService;
import com.xiaoce.zhiguang.user.domain.po.Users;
import com.xiaoce.zhiguang.user.domain.vo.ProfileResponse;
import com.xiaoce.zhiguang.user.mapper.UsersMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scripting.support.ResourceScriptSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntFunction;
import java.util.stream.Collectors;

/**
 * RelationServiceImpl
 * <p>
 *
 *
 * @author 小策
 * @date 2026/1/31 14:44
 */
@Service
@Slf4j
public class RelationServiceImpl implements IRelationService {
    private final FollowerMapper followerMapper;
    private final FollowingMapper followingMapper;
    private final OutboxMapper outboxMapper;
    private final StringRedisTemplate redis;
    private final DefaultRedisScript<Long> tokenScript;
    private final ObjectMapper objectMapper;
    private final Cache<Long,List<Long>> flwsTopCache;
    private final Cache<Long,List<Long>> fansTopCache;
    private final UsersMapper usersMapper;
    private final IUserCounterService userCounterService;
    private final UserCounterAsyncService asyncService;

    private static final int IDX_FOLLOWER = 2; // (2 - 1) * 4, 下标从 4 开始

    private static final int IDX_FOLLOWING = 1; // 下标从 0 开始

    public RelationServiceImpl(FollowerMapper followerMapper, FollowingMapper followingMapper, OutboxMapper outboxMapper, StringRedisTemplate redis,
                                 ObjectMapper objectMapper, UsersMapper usersMapper,IUserCounterService userCounterService, UserCounterAsyncService asyncService) {
        this.followerMapper = followerMapper;
        this.followingMapper = followingMapper;
        this.outboxMapper = outboxMapper;
        this.redis = redis;
        this.asyncService = asyncService;
        this.tokenScript = new DefaultRedisScript<>();
        this.userCounterService = userCounterService;
        tokenScript.setResultType(Long.class);
        tokenScript.setScriptSource(new ResourceScriptSource(new ClassPathResource("lua/token_bucket.lua")));
        this.objectMapper = objectMapper;
        this.usersMapper = usersMapper;
        // 初始化 Caffeine 本地缓存
        // maximumSize(1000): 最多缓存 1000 个大 V 用户的列表，防止内存溢出
        // expireAfterWrite(10 min): 写入 10 分钟后过期，保证数据不会太旧
        this.flwsTopCache =
                Caffeine.newBuilder().maximumSize(1000).expireAfterWrite(Duration.ofMinutes(10)).build();
        this.fansTopCache =
                Caffeine.newBuilder().maximumSize(1000).expireAfterWrite(Duration.ofMinutes(10)).build();
    }

/**
 * 根据偏移量和限制获取列表，支持本地缓存和Redis缓存
 * @param key Redis中存储的键名
 * @param offset 起始偏移量
 * @param limit 每页限制数量
 * @param rowsFetcher 用于从数据库获取数据的函数式接口
 * @param idField 用户ID字段名
 * @param tsField 时间戳字段名
 * @param localCache 本地缓存（通常是Caffeine）
 * @param userId 用户ID
 * @return 返回符合条件的长整型列表
 */
    private List<Long> getListWithOffset(String key, int offset,
                                         int limit,  IntFunction<Map<Long, Map<String, Object>>> rowsFetcher,
                                         String idField, String tsField,
                                         Cache<Long, List<Long>> localCache, long userId) {
        // ZSet 的 reverseRange 是按分数从大到小（时间倒序,时间越大，离当前时间越近）取值。
        // 比如 offset=0, limit=10，就是取第 0 到第 9 个。
        Set<String> cached = redis.opsForZSet().reverseRange(key, offset, offset + limit - 1L);
        if (cached != null && !cached.isEmpty()) {
            return toLongList(cached);
        }
        // localCache (通常是 Caffeine) 存的是极其热门的数据（比如大V的前1000个粉丝）。
        // 这样做是为了防止某个明星发微博时，Redis 被刷爆。
        List<Long> top = localCache != null ? localCache.getIfPresent(userId) : null;
        // 检查top是否不为null且不为空集合
        if (top != null && !top.isEmpty()) {
            // 计算起始索引，确保不超出集合范围
            int from = Math.min(offset, top.size());
            // 计算结束索引，确保不超出集合范围，同时考虑limit限制
            int to = Math.min(offset + limit - 1, top.size());
            // 返回从from到to的子列表的新ArrayList实例
            return new ArrayList<>(top.subList(from, to));
        }
        //缓存全挂了，只能查数据库 (回源)
        // 计算需要查多少条数据。
        // 为什么是 limit + offset？
        // 假设你要查第 2 页（offset=10, limit=10），为了保证 ZSet 的顺序连续性，
        // 这里采取了暴力策略：直接把前 20 条全查出来重修建立缓存。
        int need = Math.max(1, limit + offset);
        // 【这里调用了你传入的 Lambda】
        // 真正去执行 SQL，限制最多查 1000 条防止数据库炸裂。
        // 返回值是一个 Map，Key是ID，Value是包含字段数据的 Map。
        Map<Long, Map<String, Object>> rows = rowsFetcher.apply(Math.min(need, 1000));
        if (rows != null && !rows.isEmpty()) {
            // 3.1 填充 Redis
            // 这个函数会遍历 rows，利用反射或 Map.get(idField) 取出 ID 和 时间，
            // 然后把你查到的数据塞回 Redis ZSet 中。
            fillZSet(key, rows, idField, tsField, null);
            // 给 Redis Key 设置 2 小时过期时间
            redis.expire(key, Duration.ofHours(2));
            // 3.2 判断是否需要更新本地缓存 (大V逻辑)
            // 这里的 switch 是在判断当前查的是粉丝还是关注。
            // IDX_FOLLOWER 可能是指判断粉丝数的位置。
            int idx = switch (idField) {
                case "fromUserId" -> IDX_FOLLOWER;
                // 如果 ID 是 fromUserId，说明查的是粉丝列表
                case "toUserId" -> IDX_FOLLOWING;  // 如果 ID 是 toUserId，说明查的是关注列表
                default -> 2;
            };
            // isBigV: 判断这个 userId 在 idx 这个维度（比如粉丝数，关注数）是不是特别多？
            // 如果是大V，把这些数据也塞一份到 localCache (JVM内存) 里。
            if (localCache != null && isBigV(userId, idx)) {
                maybeUpdateTopCache(userId, key, localCache);
            }
            // 为什么不直接返回 rows？
            // 因为 ZSet 会帮我们自动排好序（按时间），直接从 Redis 取能保证顺序绝对正确。
            Set<String> filled = redis.opsForZSet().reverseRange(key, offset, offset + limit - 1L);
            return filled == null ? Collections.emptyList() : toLongList(filled);
        }
        return Collections.emptyList();
    }

/**
 * 将字符串类型的Set集合转换为Long类型的List集合
 * @param set 包含字符串的Set集合
 * @return 转换后的Long类型List集合，如果输入集合为空则返回空List
 */
    private List<Long> toLongList(Set<String> set) {
        // 检查输入集合是否为空
        if (set.isEmpty()) {
            // 如果为空，返回一个空List
            return List.of();
        }
        // 使用Stream API将字符串集合转换为Long集合
        return set.stream().map(Long::parseLong).toList();
    }
    private void fillZSet(String key,
                          Map<Long, Map<String, Object>> rows,
                          String idField,
                          String tsField,
                          Long cursor) {
        Collection<Map<String, Object>> values = rows.values();
        for (Map<String, Object> value : values) {
            Object idObj = value.get(idField);
            Object tsObj = value.get(tsField);
            if (idObj == null || tsObj == null) continue;
            long score = tsScore(tsObj);
            //场景：数据回填 你的系统发现 Redis 缺数据了，要去数据库捞第 2 页的数据（应该是 11:50 以前的）。
            // 但是！就在这一秒，有人发了一条新朋友圈，时间是 11:55。
            //如果没有 Cursor 判断： 数据库查的时候可能因为事务隔离级别或者其他原因，
            // 把这条 11:55 的新数据也带出来了。 如果不加过滤直接塞进 Redis，Redis 里就会突然多出来一条 11:55 的数据。
            // 当你还在刷 11:50 以前的老数据时，突然跳出来一条 11:55 的，这就叫**“时间线乱序”**。
            //有了 Cursor 判断 (score <= 11:50)： 就算数据库把 11:55 的那条查出来了，
            // 代码走到这一行： 11:55 <= 11:50 ? False! 直接丢弃。 这就保证了你这次往 Redis 里填的数据，
            // 严格遵守了“11:50 以前”这个界限。
            if (cursor == null || score <= cursor) {
                redis.opsForZSet().add(key, String.valueOf(idObj), score);
            }
        }
    }

    /**
     * 根据输入的对象类型获取时间戳分数
     * @param tsObj 输入的时间对象，可以是Timestamp或Date类型
     * @return 返回当前时间的时间戳毫秒数，如果输入是Timestamp或Date则返回其对应的时间戳
     */
    private long tsScore(Object tsObj) { // 方法：计算时间戳分数
        if (tsObj instanceof Timestamp ts) { // 判断是否为Timestamp类型，如果是则获取其时间戳
            return ts.getTime();
        }
        if (tsObj instanceof Date d) { // 判断是否为Date类型，如果是则获取其时间戳
            return d.getTime();
        }
        return System.currentTimeMillis(); // 如果既不是Timestamp也不是Date，则返回当前系统时间的时间戳
    }
    /**
     * 判断是否为大V（基于 followers 计数阈值）。
     * @param userId 用户ID
     * @return 是否为大V
     */
    private boolean isBigV(long userId, int idx) {
        byte[] row = redis.execute((RedisCallback<byte[]>) connection ->
                connection.stringCommands().get((("ucnt:" + userId).getBytes(StandardCharsets.UTF_8))));
        // 如果 Redis 查不到，说明是第一次关注，直接返回 false
        if (row == null || row.length < 20) return false;
        // 如果查到了，说明不是第一次关注，解析出粉丝数和关注数
        // 初始化一个长整型变量n，值为0
        long n = 0L;
        // 计算偏移量，idx减1后乘以4，用于确定在row数组中的起始位置
        int offset = (idx -1) * 4;
        // 循环4次，每次处理一个字节
        for (int i = 0; i < 4; i++) {
            // 将n左移8位，然后与当前字节进行按位或操作
            // (row[offset + i] & 0xff)确保只取低8位，防止符号扩展
            n = (n << 8) | (row[offset + i] & 0xff);
        }
        // 判断n是否大于等于500,000，并返回结果
        return n >= 500_000L;
    }
    /**
     * 可能更新顶部缓存的方法
     * @param userId 用户ID，作为缓存的键
     * @param key Redis中的键，用于获取ZSet数据
     * @param cache 本地缓存对象，用于存储获取到的数据
     */
    private void maybeUpdateTopCache(long userId, String key, Cache<Long, List<Long>> cache) {
        // 从Redis中获取ZSet的排名前500的数据（从高到低）
        Set<String> allSet = redis.opsForZSet().reverseRange(key, 0, 499);
        // 如果获取到的集合为空或null，则直接返回
        if (allSet == null || allSet.isEmpty()) return;
        // 创建一个与allSet大小相同的ArrayList，用于存储转换后的Long类型数据
        List<Long> all = new ArrayList<>(allSet.size());
        // 遍历allSet，将String类型的元素转换为Long类型并添加到all列表中
        for (String s : allSet)  all.add(Long.valueOf(s));
        // 将转换后的列表存入缓存，以userId作为键
        cache.put(userId, all);
    }
/**
 * 根据游标获取列表数据
 * 该方法实现了二级缓存查询机制，首先查询Redis缓存，若未命中则查询数据库并更新缓存
 *
 * @param key Redis中ZSet的键名
 * @param limit 需要获取的数据条数限制
 * @param cursor 游标值，用于分页获取数据，为null时表示获取最新数据
 * @param rowsFetcher 数据库查询函数，用于从数据库获取原始数据
 * @param idField 数据对象中ID字段名
 * @param tsField 数据对象中时间戳字段名
 * @return 返回Long类型的列表，包含查询到的ID值
 */
    private List<Long> getListWithCursor(String key,
                                         int limit,
                                         Long cursor,
                                         IntFunction<Map<Long, Map<String, Object>>> rowsFetcher,
                                         String idField,
                                         String tsField) {
        //ZSet 的 Score 本质是 double。当我们想获取“排行榜最顶端”或者“时间轴最顶端”的数据时，
        // 我们不知道最新的时间戳具体是几点几分，所以直接用“正无穷”来囊括所有最新的数据。
        double max = cursor == null ? Double.POSITIVE_INFINITY : cursor.doubleValue();
        // 尝试查询 Redis 缓存 (Level 1)
        // reverseRangeByScore: 按分数从大到小找。范围是 (-∞, max]。
        // offset 传 0，count 传 limit。
        Set<String> cached = redis.opsForZSet().reverseRangeByScore(key, Double.NEGATIVE_INFINITY, max, 0, limit);
        if (cached != null && !cached.isEmpty()) {
            return toLongList(cached);
        }
        // 缓存没有命中，查询数据库 (Level 2)
        int need = Math.max(limit,100);
        Map<Long, Map<String, Object>> raws = rowsFetcher.apply(need);
        if (raws != null || !raws.isEmpty()) {
            //写入缓存
            fillZSet(key, raws, idField, tsField , cursor);
            redis.expire(key, Duration.ofHours(2));
            Set<String> filled = redis.opsForZSet().reverseRangeByScore(key, Double.NEGATIVE_INFINITY, max, 0, limit);
            return filled == null ? Collections.emptyList() : toLongList(filled);
        }
        return Collections.emptyList();
    }
    /**
     * 将用户ID列表转换为用户档案响应对象列表
     * @param ids 用户ID列表
     * @return 用户档案响应对象列表，如果输入为空则返回空列表
     */
    private List<ProfileResponse> toProfiles(List<Long> ids) {
        // 如果输入的ID列表为空，直接返回空列表
        if (CollectionUtil.isEmpty(ids)) return Collections.emptyList();
        // 根据ID列表查询用户信息
        List<Users> users = usersMapper.selectList(new QueryWrapper<Users>().lambda().in(Users::getId, ids));
        // 将用户列表转换为以用户ID为键的Map，过滤掉null值
        Map<Long, Users> map = users.stream().filter(Objects::isNull).collect(Collectors.toMap(Users::getId, u -> u));
        // 创建结果列表，初始化大小与输入ID列表相同
        List<ProfileResponse> profiles = new ArrayList<>(ids.size());
        // 遍历ID列表，为每个ID构建档案响应对象
        for (Long id : ids) {
            // 从Map中获取用户对象
            Users u = map.get(id);
            // 如果用户不存在则跳过
            if (u == null) continue;
            // 将用户实体转换为档案响应对象并添加到结果列表
            profiles.add(ProfileResponse.fromEntity(u));
        }
        return profiles;
    }
    /**
     * 关注操作，限流通过令牌桶，并写入 Outbox 以异步构建缓存与粉丝表。
     * @param fromUserId 发起关注的用户ID（谁点的关注）
     * @param toUserId 被关注的用户ID（关注了谁）
     * @return 是否关注成功
     */
    @Override
    @Transactional
    public boolean follow(long fromUserId, long toUserId) {
        // ========== 第一步：令牌桶限流（防止恶意刷关注） ==========
        // "100" 是ARGV[1]，令牌桶容量（最多100个令牌）
        // "1" 是ARGV[2]，每秒恢复1个令牌
        Long ok = redis.execute(tokenScript, List.of("r1:follow:" + fromUserId), "100", "1");
        if (ok == 0L) {
            return false; //关注失败
        }
        // ThreadLocalRandom.current() 获取当前线程的随机数生成器
        // .nextLong(Long.MAX_VALUE) 生成0到Long.MAX_VALUE之间的随机数
        long id = ThreadLocalRandom.current().nextLong(Long.MAX_VALUE);
        Following following =  Following.builder()
                .id(id)
                .fromUserId(fromUserId)
                .toUserId(toUserId)
                .relStatus(FollowingStatus.FOLLOWING_SUCCESS.getCode())
                .build();
        int success = followingMapper.insert(following);
        if (success > 0) {
            try {
                // 生成事件ID（也是随机的）
                long outId  = ThreadLocalRandom.current().nextLong(Long.MAX_VALUE);
                // 创建事件对象："FollowCreated"表示关注创建事件
                RelationEvent event = new RelationEvent("FollowCreated", fromUserId, toUserId, id);
                // 把事件对象转成JSON字符串（像把东西打包成快递）
                String payload = objectMapper.writeValueAsString(event);
                Outbox outbox = Outbox.builder()
                        .id(outId) //事件id
                        .aggregateId(id) //业务id
                        .aggregateType("FollowCreated") //业务类型
                        .payload(payload) //载荷
                        .type("following") //事件类型
                        .build();
                outboxMapper.insert(outbox);
            } catch (JsonProcessingException ignore) {

            }
            return true;
        }
        return false;
    }

    /**
     * 取消关注操作，并写入 Outbox 事件。
     * @param fromUserId 发起取消关注的用户ID
     * @param toUserId 被取消关注的用户ID
     * @return 是否取消成功
     */
    @Override
    @Transactional
    public boolean unfollow(long fromUserId, long toUserId) {
        //更新关注表，将状态改为0
// 创建一个Following对象，使用建造者模式设置关系状态为"取消关注"
        Following following = Following.builder()
                .relStatus(FollowingStatus.FOLLOWING_CANCEL.getCode())  // 设置关系状态码为"取消关注"
                .build();
        // 创建一个LambdaUpdateWrapper对象，用于构建数据库更新条件
        LambdaUpdateWrapper<Following> wrapper = new LambdaUpdateWrapper<>();
        // 设置更新条件：fromUserId字段等于传入的fromUserId值
        wrapper.eq(Following::getFromUserId,fromUserId)
        // 添加条件：toUserId字段等于传入的toUserId值
                .eq(Following::getToUserId,toUserId)
        // 设置更新操作：将relStatus字段更新为following对象中的relStatus值
                .set(Following::getRelStatus,following.getRelStatus());
        // 执行更新操作，并返回受影响的行数
        int success = followingMapper.update(following,wrapper);
        if (success > 0) {
            try {
                Long outId = ThreadLocalRandom.current().nextLong(Long.MAX_VALUE);
                RelationEvent event = new RelationEvent("FollowCanceled", fromUserId, toUserId, null);
                // 把事件对象转成JSON字符串（像把东西打包成快递）
                String payload = objectMapper.writeValueAsString(event);
                Outbox outbox = Outbox.builder()
                        .id(outId) //事件id
                        .aggregateId(null) //业务id
                        .aggregateType("FollowCanceled") //业务类型
                        .payload(payload) //载荷
                        .type("following") //事件类型
                        .build();
                outboxMapper.insert(outbox);
            } catch (JsonProcessingException ignore) {

            }
            return true;
        }
        return false;
    }

    @Override
    /**
     * 判断用户是否关注了另一个用户
     * @param fromUserId 发起关注请求的用户ID
     * @param toUserId 被关注的用户ID
     * @return 如果关注关系存在则返回true，否则返回false
     */
    public boolean isFollowing(long fromUserId, long toUserId) {
        // 创建Lambda查询包装器
        LambdaQueryWrapper<Following> wrapper = new LambdaQueryWrapper<>();
        // 设置查询条件：fromUserId等于传入的fromUserId且toUserId等于传入的toUserId
        wrapper.eq(Following::getFromUserId,fromUserId)
                .eq(Following::getToUserId,toUserId);
        // 查询数据库中符合条件的关注记录数量，如果大于0则表示存在关注关系
        return followingMapper.selectCount(wrapper) > 0;
    }
    /**
     * 获取关注列表（偏移分页），优先读取 Redis ZSet，未命中时回填并设置 TTL。
     * @param userId 用户ID
     * @param limit 返回数量上限
     * @param offset 偏移量
     * @return 关注的用户ID列表
     */
    @Override
    public List<Long> following(long userId, int limit, int offset) {
        String key = "uf:flws:" + userId;  // 用户关注的ZSet键
        return getListWithOffset(
                key,   // Redis键
                offset, // ZREVRANGE offset limit
                limit,// 分页大小
                //【关键】这是一个“回调函数”（Lambda表达式）。
                // 意思就是：如果 Redis 和 本地缓存都没数据，请执行这段代码去数据库查。
                // 这里的 'need' 是工具方法算出来的：到底需要从数据库查多少条数据才能填满缓存。
                need -> followingMapper.listFollowingRows(userId, need, 0),
                "toUserId",             // 数据库返回的字段名
                "createdAt",            // 时间戳字段名
                flwsTopCache,           // 二级缓存（Caffeine）
                userId// 用户ID
        );
    }
    /**
     * 获取粉丝列表（偏移分页），ZSet 优先，DB 回填并设置 TTL。
     * @param userId 用户ID
     * @param limit 返回数量上限
     * @param offset 偏移量
     * @return 粉丝用户ID列表
     */
    @Override
    public List<Long> followers(long userId, int limit, int offset) {
        String key = "uf:fans:" + userId;
        return getListWithOffset(
                key,   // Redis键
                offset, // 偏移量
                limit,// 分页大小
                //【关键】这是一个“回调函数”（Lambda表达式）。
                // 意思就是：如果 Redis 和 本地缓存都没数据，请执行这段代码去数据库查。
                // 这里的 'need' 是工具方法算出来的：到底需要从数据库查多少条数据才能填满缓存。
                need -> followerMapper.listFollowerRows(userId, need, 0),
                "fromUserId",             // 数据库返回的字段名
                "createdAt",            // 时间戳字段名
                fansTopCache,           // 二级缓存（Caffeine）
                userId// 用户ID
        );

    }

    /**
     * 查询双方关系状态,方便前端去渲染
     * @param userId 当前用户ID
     * @param otherUserId 对方用户ID
     * @return 三态关系：following/followedBy/mutual
     */
    @Override
    public Map<String, Boolean> relationStatus(long userId, long otherUserId) {
        // 检查当前用户是否关注了另一个用户
        boolean following = isFollowing(userId, otherUserId);
        // 检查另一个用户是否关注了当前用户
        boolean followedBy = isFollowing(otherUserId, userId);
        // 判断是否互相关注
        boolean mutual = following && followedBy;
        // 创建一个LinkedHashMap来存储关注关系状态
        Map<String, Boolean> m = new LinkedHashMap<>();
        // 将当前用户关注对方的状态存入map
        m.put("following", following);
        // 将对方关注当前用户的状态存入map
        m.put("followedBy", followedBy);
        // 将互相关注的状态存入map
        m.put("mutual", mutual);
        // 返回包含关注关系状态的map
        return m;
    }

/**
 * 获取用户关注列表的分页数据
 * @param userId 用户ID
 * @param limit 每页显示的数据条数
 * @param cursor 分页游标，用于获取下一页数据
 * @return 返回关注用户ID列表
 */
    @Override
    public List<Long> followingCursor(long userId, int limit, Long cursor) {
    // 构建Redis中的关注列表键
        String key = "uf:flws:" + userId;
    // 使用带游标的分页方法获取关注列表
        return getListWithCursor(
                key,           // Redis中的键
                limit,         // 每页条数
                cursor,        // 分页游标
                need -> followingMapper.listFollowingRows(userId, need, 0),  // 查询函数
                "toUserId",    // 结果映射字段
                "createdAt"    // 排序字段
        );
    }

    @Override
/**
 * 获取指定用户的粉丝列表，支持分页查询
 * @param userId 用户ID
 * @param limit 每页返回的记录数
 * @param cursor 分页游标，用于获取下一页数据，null表示从第一页开始
 * @return 返回粉丝ID列表
 */
    public List<Long> followersCursor(long userId, int limit, Long cursor) {
    // 构建Redis中存储粉丝列表的键
        String key = "uf:fans:" + userId;
    // 使用带游标的分页查询方法获取粉丝列表
        return getListWithCursor(
                key,           // Redis中的键
                limit,         // 每页条数
                cursor,        // 分页游标
                need -> followerMapper.listFollowerRows(userId, need, 0),  // 查询函数
                "toUserId",    // 结果映射字段
                "createdAt"    // 排序字段
        );
    }

/**
 * 获取用户关注列表的个人信息
 * @param userId 用户ID
 * @param limit 返回结果的最大数量
 * @param offset 分页偏移量
 * @param cursor 分页游标，用于分页查询
 * @return 返回关注用户的个人信息列表
 */
    @Override
    public List<ProfileResponse> followingProfiles(long userId, int limit, int offset, Long cursor) {
    // 根据cursor是否存在选择不同的查询方式
    // 如果cursor不为null，使用followingCursor方法进行分页查询
    // 如果cursor为null，使用following方法进行常规分页查询
        List<Long> ids =  cursor != null ? followingCursor(userId, limit, cursor)
                : following(userId, limit, offset);
    // 将查询到的用户ID列表转换为个人信息响应列表
        return toProfiles(ids);
    }



/**
 * 根据用户ID获取关注者资料列表
 * 支持分页查询和基于游标的分页两种方式
 *
 * @param userId 用户ID
 * @param limit 每页返回的记录数
 * @param offset 分页偏移量（当cursor为null时使用）
 * @param cursor 分页游标（用于实现基于游标的分页）
 * @return 关注者资料列表
 */
    @Override
    public List<ProfileResponse> followersProfiles(long userId, int limit, int offset, Long cursor) {
    // 根据cursor是否存在选择不同的分页方式
    // 如果cursor不为null，使用基于游标的分页方式
    // 如果cursor为null，使用传统的limit-offset分页方式
        List<Long> ids = cursor != null ? followersCursor(userId, limit, cursor)
                : followers(userId, limit, offset);
    // 将用户ID列表转换为ProfileResponse对象列表并返回
        return toProfiles(ids);
    }

    @Override
    public Map<String, Long> counter(long userId) {
        // 1. 先去 redis 中的 sds 获取数据
        byte[] rows = redis.execute((RedisCallback<byte[]>) connection ->
                connection.stringCommands().get(("ucnt:" + userId).getBytes(StandardCharsets.UTF_8))
        );
        Map<String, Long> result = new LinkedHashMap<>();
        // 2. 当前 redis 中没有数据或者其结构出现问题，则进行【同步重建】
        // (解释：如果是第一次访问，或者缓存彻底飞了，当前用户只能等一等，保证能拿到数据)
        if(rows == null || rows.length < UserCounterSchema.SCHEMA_LEN * UserCounterSchema.FIELD_SIZE) {
            try {
                userCounterService.rebuildAllCounters(userId);
            } catch (Exception e) {
                log.error("重建用户计数器失败", e);
            }
        }
        // 3. 重建后再拿一次数据
        rows = redis.execute((RedisCallback<byte[]>) connection ->
                connection.stringCommands().get(("ucnt:" + userId).getBytes(StandardCharsets.UTF_8)));

        // 4. 还是有问题（比如数据库崩了兜底），直接返回全 0，防止前端页面报错空白
        if(rows == null || rows.length < UserCounterSchema.SCHEMA_LEN * UserCounterSchema.FIELD_SIZE){
            result.put("followings", 0L);
            result.put("followers", 0L);
            result.put("posts", 0L);
            result.put("likedPosts", 0L);
            result.put("favedPosts", 0L);
            return result;
        }

        // 5. 解析 Redis 缓存里的数据
        byte[] buf = rows;
        final int seg = buf.length / UserCounterSchema.FIELD_SIZE;
        long followings = readInt32BE(buf,UserCounterSchema.IDX_FOLLOWING);
        long followers = readInt32BE(buf,UserCounterSchema.IDX_FOLLOWER);
        long posts = readInt32BE(buf, UserCounterSchema.IDX_POST);
        // 6. 【高并发核心逻辑】：触发式异步对账
        String chkKey = "ucnt:chk:" + userId;
        // 使用 SETNX 充当分布式定时器：每 300 秒内，只允许一位幸运儿触发对账逻辑
        Boolean doCheck = redis.opsForValue().setIfAbsent(chkKey, "1", java.time.Duration.ofSeconds(300));
        if (Boolean.TRUE.equals(doCheck)){
            // 抢到对账资格了！呼叫异步线程去后台默默查库比对，主线程绝不停留！
            asyncService.asyncCheckAndRebuild(userId, seg, followings, followers, posts);
        }
        // 7. 直接将 Redis 中拿到的数据（或者是刚才同步重建后的数据）返回给前端
        // 极致响应，哪怕这次是旧的，如果有问题，后台异步线程一会儿就修好了
        result.put("followings", followings);
        result.put("followers", followers);
        result.put("posts", posts);
        result.put("likedPosts", readInt32BE(buf, UserCounterSchema.IDX_LIKE_GOT));
        result.put("favedPosts", readInt32BE(buf, UserCounterSchema.IDX_FAV_GOT));

        return result;
    }

/**
 * 从字节数组中读取32位大端序整数
 * @param buf 输入的字节数组
 * @param idx 起始索引位置
 * @return 解析得到的32位长整数值，如果索引超出范围则返回0
 */
    private Long readInt32BE(byte[] buf, int idx) {
    // 检查索引是否超出有效范围
        if (idx > UserCounterSchema.SCHEMA_LEN || idx < 1) return 0L;
    // 初始化结果值为0
        Long result = 0L;
    // 计算实际的字节偏移量（因为索引从1开始）
        int offset = (idx - 1) * UserCounterSchema.FIELD_SIZE;
    // 循环处理4个字节（32位）
        for (int i = 0; i < UserCounterSchema.FIELD_SIZE; i++) {
        // 将已有结果左移8位，然后与当前字节的值进行或运算
        // 这样实现大端序字节的组合
            result = (result << 8) | (buf[offset + i] & 0xFF);
        }
    // 返回最终结果
        return result;
    }
}
