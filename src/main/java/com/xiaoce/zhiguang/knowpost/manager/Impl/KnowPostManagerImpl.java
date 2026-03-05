package com.xiaoce.zhiguang.knowpost.manager.Impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.xiaoce.zhiguang.common.utils.BeanCopyUtils;
import com.xiaoce.zhiguang.common.utils.CollectionUtil;
import com.xiaoce.zhiguang.knowpost.domain.po.KnowPostFeedRow;
import com.xiaoce.zhiguang.knowpost.domain.po.KnowPosts;
import com.xiaoce.zhiguang.knowpost.manager.KnowPostManager;
import com.xiaoce.zhiguang.knowpost.mapper.KnowPostsMapper;
import com.xiaoce.zhiguang.user.domain.po.Users;
import com.xiaoce.zhiguang.user.service.IUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * KnowPostManagerImpl
 * <p>
 * TODO: 请在此处简要描述类的功能
 *
 * @author 小策
 * @date 2026/2/14 21:57
 */
@Component
@RequiredArgsConstructor
public class KnowPostManagerImpl extends ServiceImpl<KnowPostsMapper, KnowPosts> implements KnowPostManager {
    private final IUserService userService;

    @Override
    public List<KnowPosts> queryFixedLimitKnowPostsInfo(int limit, int offset) {
        return lambdaQuery().eq(KnowPosts::getStatus, "published")
                .eq(KnowPosts::getVisible, "public")
                .orderByDesc(KnowPosts::getPublishTime)
                .last("limit " + limit + " offset " + offset)
                .list();
    }

    @Override
    /**
     * 查询包含用户信息的知识帖子列表
     * @param limit 限制返回的记录数量
     * @param offset 偏移量，用于分页
     * @return 包含用户详细信息的帖子行列表
     */
    public List<KnowPostFeedRow> queryKnowPostsContainUserInfo(int limit, int offset) {
        // 查询指定限制数量的帖子信息
        List<KnowPosts> knowPosts = queryFixedLimitKnowPostsInfo(limit, offset);
        // 填充用户详细信息并返回结果
        return fillUserDetail(knowPosts);
    }

    /**
     * 通用方法：将 KnowPosts 列表转换为 FeedRow，并批量填充作者信息
     * @param posts 原始帖子列表
     * @return 填充好头像昵称的 VO 列表
     */
    private List<KnowPostFeedRow> fillUserDetail(List<KnowPosts> posts) {
        if (CollectionUtil.isEmpty(posts)) {
            return Collections.emptyList();
        }

        // 1. 提取作者 ID (去重 + 非空过滤) -> 避免重复查库
        List<Long> userIds = posts.stream()
                .map(KnowPosts::getCreatorId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());

        // 2. 批量查询用户信息 (防崩设计)
        Map<Long, Users> userMap = Collections.emptyMap();
        if (CollectionUtil.isNotEmpty(userIds)) {
            List<Users> users = userService.listByIds(userIds);
            if (CollectionUtil.isNotEmpty(users)) {
                // (k1, k2) -> k1 是为了防止数据库有脏数据导致 ID 重复报错
                userMap = users.stream().collect(Collectors.toMap(
                        Users::getId, Function.identity(), (k1, k2) -> k1
                ));
            }
        }

        // 3. 组装结果
        Map<Long, Users> finalUserMap = userMap; // Lambda 需要 final 变量
        return posts.stream().map(post -> {
            // 复制基础属性
            KnowPostFeedRow row = BeanCopyUtils.copy(post, KnowPostFeedRow.class);

            // 填充作者信息
            Users user = finalUserMap.get(post.getCreatorId());
            if (user != null) {
                row.setAuthorAvatar(user.getAvatar());
                row.setAuthorNickname(user.getNickname());
                row.setAuthorTagJson(user.getTagsJson());
            } else {
                // 兜底逻辑：作者号没了
                row.setAuthorAvatar(""); // 这里可以填默认头像 URL
                row.setAuthorNickname("未知用户");
                row.setAuthorTagJson("[]");
            }
            return row;
        }).collect(Collectors.toList());
    }

}
