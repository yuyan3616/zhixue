package com.xiaoce.zhiguang.counter.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.xiaoce.zhiguang.counter.schema.UserCounterSchema;
import com.xiaoce.zhiguang.counter.service.IUserCounterService;
import com.xiaoce.zhiguang.knowpost.domain.po.KnowPosts;
import com.xiaoce.zhiguang.knowpost.mapper.KnowPostsMapper;
import com.xiaoce.zhiguang.relation.Enum.FollowingStatus;
import com.xiaoce.zhiguang.relation.domain.po.Follower;
import com.xiaoce.zhiguang.relation.domain.po.Following;
import com.xiaoce.zhiguang.relation.mapper.FollowerMapper;
import com.xiaoce.zhiguang.relation.mapper.FollowingMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * UserCounterAsyncService
 * <p>
 * TODO: 请在此处简要描述类的功能
 *
 * @author 小策
 * @date 2026/2/19 18:26
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class UserCounterAsyncService {
    private final IUserCounterService userCounterService;
    private final FollowingMapper followingMapper;
    private final FollowerMapper followerMapper;
    private final KnowPostsMapper knowPostsMapper;
    @Async("taskExecutor")
    public void asyncCheckAndRebuild(long userId, int redisSeg, long redisFollowings, long redisFollowers, long redisPosts) {
        log.info("开始为用户 {} 进行数据对账...", userId);
        boolean isDbQuerySuccess = true;
        Long dbFollowings = 0L;
        Long dbFollowers = 0L;
        Long dbPosts = 0L;

        // 1. 查数据库绝对真实数据 (包在 try-catch 中防崩溃)
        try {
            dbFollowings =  followingMapper.selectCount(new LambdaQueryWrapper<Following>()
                    .eq(Following::getFromUserId, userId)
                    .eq(Following::getRelStatus , FollowingStatus.FOLLOWING_SUCCESS.getCode()));
            dbFollowers =  followerMapper.selectCount(new LambdaQueryWrapper<Follower>()
                    .eq(Follower::getToUserId, userId)
                    .eq(Follower::getRelStatus , FollowingStatus.FOLLOWING_SUCCESS.getCode()));
            dbPosts = knowPostsMapper.selectCount(new LambdaQueryWrapper<KnowPosts>()
                    .eq(KnowPosts::getCreatorId,userId)
                    .eq(KnowPosts::getStatus,"published")); // 查已发布的帖子
        } catch (Exception e) {
            isDbQuerySuccess = false;
            log.error("异步对账查询数据库失败", e);
        }
        // 2. 比对数据
        if (isDbQuerySuccess && (redisSeg != UserCounterSchema.SCHEMA_LEN
                || redisFollowings != dbFollowings
                || redisFollowers != dbFollowers
                || redisPosts != dbPosts)) {
            log.warn("发现用户 {} 数据不一致，正在默默重建缓存...", userId);
            userCounterService.rebuildAllCounters(userId);
            log.info("【异步后厨】用户 {} 缓存重建完毕！", userId);
        }else {
            log.info("用户 {} 数据一致，无需重建缓存", userId);
        }
    }
}
