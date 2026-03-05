package com.xiaoce.zhiguang.relation.event;

import com.xiaoce.zhiguang.counter.service.IUserCounterService;
import com.xiaoce.zhiguang.relation.Enum.FollowingStatus;
import com.xiaoce.zhiguang.relation.Enum.RelationEventType;
import com.xiaoce.zhiguang.relation.domain.po.Follower;
import com.xiaoce.zhiguang.relation.mapper.FollowerMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * RelationEventProcessor
 * <p>
 * 通过订阅outbox和kafka异步更新粉丝表，作为关注表的伪从
 *
 * @author 小策
 * @date 2026/2/5 14:58
 */
@Service
@RequiredArgsConstructor
public class RelationEventProcessor {
    private final StringRedisTemplate redis;
    private final FollowerMapper followerMapper;
    private final IUserCounterService userCounterService;

    public void process(RelationEvent evt) {
        String dk = "dedup:rel:" + evt.type() + ":" + evt.fromUserId() + ":" + evt.toUserId() + ":" + (evt.id() == null ? "0" : String.valueOf(evt.id()));
        Boolean first = redis.opsForValue().setIfAbsent(dk, "1", Duration.ofMinutes(10));
        if(first == null || !first) return;
        //如果是关注事件,为什么是更新粉丝表？当用户点击关注的时候，粉丝表是关注表的伪从，通过outbox和kafka异步更新
        if (evt.type().equals(RelationEventType.FollowCreated.getDesc())) {
            //更新粉丝表
            Follower follower = Follower.builder()
                    .id(evt.id())
                    .fromUserId(evt.fromUserId())
                    .toUserId(evt.toUserId())
                    .relStatus(FollowingStatus.FOLLOWING_SUCCESS.getCode())
                    .build();
            followerMapper.insertOrUpdate(follower);
            //更新关注表与粉丝表缓存
            long now = System.currentTimeMillis();
            redis.opsForZSet().add("uf:flws:" + evt.fromUserId(), String.valueOf(evt.toUserId()), now);
            redis.opsForZSet().add("uf:fans:" + evt.toUserId(), String.valueOf(evt.fromUserId()), now);
            redis.expire("uf:flws:" + evt.fromUserId(), Duration.ofHours(2));
            redis.expire("uf:fans:" + evt.toUserId(), Duration.ofHours(2));
            //更新计数器
            userCounterService.incrementFollowers(evt.toUserId(),1);
            userCounterService.incrementFollowings(evt.fromUserId(),1);
        }
        else if (evt.type().equals(RelationEventType.FollowCanceled.getDesc())) {
            //更新关注
            Follower follower = Follower.builder()
                    .id(evt.id())
                    .fromUserId(evt.fromUserId())
                    .toUserId(evt.toUserId())
                    .relStatus(FollowingStatus.FOLLOWING_CANCEL.getCode())
                    .build();
            followerMapper.insertOrUpdate(follower);

            // 更新关注表与粉丝表缓存：移除 ZSet 项并刷新 TTL
            redis.opsForZSet().remove("uf:flws:" + evt.fromUserId(), String.valueOf(evt.toUserId()));
            redis.opsForZSet().remove("uf:fans:" + evt.toUserId(), String.valueOf(evt.fromUserId()));
            redis.expire("uf:flws:" + evt.fromUserId(), Duration.ofHours(2));
            redis.expire("uf:fans:" + evt.toUserId(), Duration.ofHours(2));

            // 更新关注数与粉丝数
            userCounterService.incrementFollowings(evt.fromUserId(), -1);
            userCounterService.incrementFollowers(evt.toUserId(), -1);
        }

    }
}
