package com.xiaoce.zhiguang.counter.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.xiaoce.zhiguang.common.constant.counter.UserCounterKeys;
import com.xiaoce.zhiguang.common.utils.CollectionUtil;
import com.xiaoce.zhiguang.counter.schema.UserCounterSchema;
import com.xiaoce.zhiguang.counter.service.IUserCounterService;
import com.xiaoce.zhiguang.knowpost.domain.po.KnowPosts;
import com.xiaoce.zhiguang.knowpost.mapper.KnowPostsMapper;
import com.xiaoce.zhiguang.relation.domain.po.Follower;
import com.xiaoce.zhiguang.relation.domain.po.Following;
import com.xiaoce.zhiguang.relation.mapper.FollowerMapper;
import com.xiaoce.zhiguang.relation.mapper.FollowingMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scripting.support.ResourceScriptSource;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * UserCounterService
 * <p>
 * 用户维度计数服务实现。
 * 职责：
 *  - 异步维护关注/粉丝/发文/获赞/获收藏计数（SDS）；
 *  - 提供按需重建能力以纠偏异常；
 *  - 重建过程聚合作者所有内容的获赞/获收藏总数。
 *
 * @author 小策
 * @date 2026/1/22 17:25
 */
@Service
public class UserCounterService implements IUserCounterService {
    private final StringRedisTemplate redis;
    private final DefaultRedisScript<Long> inScript;
    private final CounterService counterService;
    private final KnowPostsMapper knowPostsMapper;
    private final FollowerMapper followerMapper;
    private final FollowingMapper followingMapper;
    public UserCounterService(StringRedisTemplate redis, CounterService counterService,
                              KnowPostsMapper knowPostsMapper,FollowerMapper followerMapper, FollowingMapper followingMapper ) {
        this.redis = redis;
        this.counterService = counterService;
        this.knowPostsMapper = knowPostsMapper;
        this.followerMapper = followerMapper;
        this.followingMapper = followingMapper;
        this.inScript = new DefaultRedisScript<>();
        this.inScript.setResultType(Long.class);
        this.inScript.setScriptSource(new ResourceScriptSource(new ClassPathResource("lua/userIncrement.lua")));
    }

    /**
     * 以大端序（Big-Endian）方式将一个32位长整型值写入字节数组
     *
     * @param buf 目标字节数组
     * @param off 写入位置的偏移量
     * @param val 要写入的32位长整型值
     */
    private void write32be(byte[] buf, int off, Long val) {
        // 确保数值在32位无符号整数范围内（0到0xFFFFFFFF）
        long n = Math.max(0, Math.min(val, 0xFFFF_FFFFL));
        // 将高8位（第24-31位）写入数组
            buf[off] = (byte)((n >>> 24) & 0xFF);
        // 将中高8位（第16-23位）写入数组
            buf[off + 1] = (byte)((n >>> 16) & 0xFF);
        // 将中低8位（第8-15位）写入数组
            buf[off + 2] = (byte)((n >>> 8) & 0xFF);
            // 将低8位（第0-7位）写入数组
            buf[off + 3] = (byte)(n & 0xFF);
    }
    /**
     * 从字节数组中读取4个字节，并按大端序转换为long类型
     * @param buf 输入的字节数组
     * @param off 开始读取的位置偏移量
     * @return 转换后的long值，如果输入无效则返回0
     */
    private long read32be(byte[] buf, int off){
        // 检查输入参数是否有效
        if (buf == null || buf.length < off + 4) {
            return 0L;
        }
        Long n = 0L;
        // 循环4次，每次处理一个字节
        for (int i = 0; i < 4; i++) {
            // 将n左移8位，与当前字节的值进行或运算
            // 使用0xFF确保字节转换为无符号值
            n = (n<<8) | (buf[off + i] & 0xFF);
        }
        return n;
    }
    @Override
    /**
     * 增加用户关注数量的方法
     * @param userId 用户ID
     * @param delta 增加的数值，可以为正数（增加关注）或负数（减少关注）
     */
    public void incrementFollowings(long userId, int delta) {
        // 根据用户ID生成Redis中的键
        String key = UserCounterKeys.sdsKey(userId);
        // 执行Redis脚本，传入相关参数
        // 参数包括：脚本对象、键列表、模式长度、字段大小、字段索引和增量值
        redis.execute(inScript, List.of(key),  String.valueOf(UserCounterSchema.SCHEMA_LEN),
                String.valueOf(UserCounterSchema.FIELD_SIZE),
                String.valueOf(UserCounterSchema.IDX_FOLLOWING),  String.valueOf(delta));
    }

    /**
     * 增加指定用户的粉丝数量
     * @param userId 用户ID，用于唯一标识用户
     * @param delta 增量值，表示粉丝数量的变化值
     */
    @Override
    public void incrementFollowers(long userId, int delta) {
        // 根据用户ID生成Redis中的键
        String key = UserCounterKeys.sdsKey(userId);
        // 执行Redis脚本，传入相关参数
        // 参数包括：脚本对象、键列表、模式长度、字段大小、字段索引和增量值
        redis.execute(inScript, List.of(key),
                String.valueOf(UserCounterSchema.SCHEMA_LEN), String.valueOf(UserCounterSchema.FIELD_SIZE),
                String.valueOf(UserCounterSchema.IDX_FOLLOWER),  String.valueOf(delta));
    }

    /**
     * 增加用户发帖数量的方法
     * @param userId 用户ID，用于标识特定的用户
     * @param delta 增量值，表示发帖数量的变化量
     */
    @Override
    public void incrementPosts(long userId, int delta) {
        // 根据用户ID生成Redis中的键
        String key = UserCounterKeys.sdsKey(userId);
        // 执行Redis脚本，传入相关参数
        // 参数包括：脚本对象、键列表、模式长度、字段大小、字段索引和增量值
        redis.execute(inScript, List.of(key),
               String.valueOf( UserCounterSchema.SCHEMA_LEN),
               String.valueOf(UserCounterSchema.FIELD_SIZE),
                String.valueOf( UserCounterSchema.IDX_POST),
                String.valueOf(delta));
    }
    /**
     * 增加用户收到的点赞数
     * @param userId 用户ID
     * @param delta 增量值（正数表示增加，负数表示减少）
     */
    @Override
    public void incrementLikesReceived(long userId, int delta) {
        // 根据用户ID生成Redis中的键
        String key = UserCounterKeys.sdsKey(userId);
        // 执行Redis脚本，传入相关参数
        // 参数包括：脚本对象、键列表、模式长度、字段大小、字段索引和增量值
        redis.execute(inScript, List.of(key),
                String.valueOf(UserCounterSchema.SCHEMA_LEN),
                String.valueOf(UserCounterSchema.FIELD_SIZE) ,
                String.valueOf( UserCounterSchema.IDX_LIKE_GOT),
                String.valueOf(delta));
    }
    /**
     * 增加用户收到的收藏数
     * @param userId 用户ID
     * @param delta 增量值（正数表示增加，负数表示减少）
     */
    @Override
    public void incrementFavsReceived(long userId, int delta) {
        // 根据用户ID生成Redis中的键
        String key = UserCounterKeys.sdsKey(userId);
        // 执行Redis脚本，传入相关参数
        redis.execute(inScript, List.of(key),
                String.valueOf(UserCounterSchema.SCHEMA_LEN),
                String.valueOf(UserCounterSchema.FIELD_SIZE),
                String.valueOf(UserCounterSchema.IDX_FAV_GOT),
                String.valueOf(delta));
    }

/**
 * 重建用户所有计数器的方法
 * @param userId 用户ID，用于标识需要重建计数器的用户
 */
    @Override
    public void rebuildAllCounters(long userId) {
    // 构建Redis中的键值
        String key = UserCounterKeys.sdsKey(userId);
    // 从Redis中获取原始计数器数据
        byte[] raw = redis.execute((RedisCallback<byte[]>) connection -> connection.stringCommands().get(key.getBytes(StandardCharsets.UTF_8)));
    // 创建新的字节数组用于存储计数器数据
        byte[] newRaw = new byte[UserCounterSchema.SCHEMA_LEN * UserCounterSchema.FIELD_SIZE];
        //若有数据，则保存，按需覆盖
        if (raw != null && raw.length == newRaw.length) {
            System.arraycopy(raw, 0, newRaw, 0, raw.length);
        }
        //查出粉丝，关注等相关数据
        Long followers = followerMapper.selectCount(Wrappers.<Follower>lambdaQuery().eq(Follower::getToUserId, userId));
        Long followings = followingMapper.selectCount(Wrappers.<Following>lambdaQuery().eq(Following::getFromUserId, userId));
        //查出用户所有文章的获赞和收藏总数
        List<KnowPosts> knowPosts = knowPostsMapper.selectList(
                Wrappers.<KnowPosts>lambdaQuery().eq(KnowPosts::getCreatorId, userId)
                        .eq(KnowPosts::getStatus, "published"));
        Long like = 0L; //点赞总数
        Long fav = 0L; //收藏总数
        Long posts = 0L; //发帖总数
        if (CollectionUtil.isNotEmpty(knowPosts)) {
            //获取所有知文id
            List<String> ids = knowPosts.stream().map(KnowPosts::getId).map(String::valueOf).toList();
            //获取到已经发布的帖子数量
            posts = (long) ids.size();
            //通过批量查询查询到当前所有知文id下已经点赞和收藏的总数
            Map<String, Map<String, Long>> result =
                    counterService.getCountsBatch("knowpost", ids, List.of("like", "fav"));
            //统计点赞和收藏总数
            for (String id : ids) {
                //获取到当前指纹id下的点赞和收藏总数
                Map<String, Long> count = result.get(id);
                //累加点赞和收藏总数
                if (count != null) {
                    like += count.getOrDefault("like", 0L);
                    fav += count.getOrDefault("fav", 0L);
                }
            }
        }
        //将数据写入到newRaw中,这里 -1的原因是字节数组的下标是从0开始，而lua下标是从1开始的
        write32be(newRaw,(UserCounterSchema.IDX_POST - 1) * UserCounterSchema.FIELD_SIZE, posts);
        write32be(newRaw,(UserCounterSchema.IDX_FOLLOWER - 1) * UserCounterSchema.FIELD_SIZE, followers);
        write32be(newRaw,(UserCounterSchema.IDX_FOLLOWING - 1) * UserCounterSchema.FIELD_SIZE, followings);
        write32be(newRaw,(UserCounterSchema.IDX_LIKE_GOT - 1) * UserCounterSchema.FIELD_SIZE, like);
        write32be(newRaw,(UserCounterSchema.IDX_FAV_GOT - 1) * UserCounterSchema.FIELD_SIZE, fav);
        //写回sds
        redis.execute((RedisCallback<Void>) connection ->{
            connection.stringCommands().set(key.getBytes(StandardCharsets.UTF_8), newRaw);
            return null;
                });
    }

}
