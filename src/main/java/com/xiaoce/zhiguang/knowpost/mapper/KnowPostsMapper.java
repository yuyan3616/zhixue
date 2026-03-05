package com.xiaoce.zhiguang.knowpost.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xiaoce.zhiguang.knowpost.domain.po.KnowPostDetailRow;
import com.xiaoce.zhiguang.knowpost.domain.po.KnowPostFeedRow;
import com.xiaoce.zhiguang.knowpost.domain.po.KnowPosts;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * <p>
 * 知识库文章表 Mapper 接口
 * </p>
 *
 * @author 小策
 * @since 2026-01-20
 */
public interface KnowPostsMapper extends BaseMapper<KnowPosts> {
    // 首页 Feed 列表（已发布、公开可见），置顶优先，其次按发布时间倒序。
    List<KnowPostFeedRow> listFeedPublic(@Param("limit") int limit,
                                         @Param("offset") int offset);

/**
 * 根据ID查找详情信息的方法
 * @param id 要查找的详情ID
 * @return 返回找到的详情对象，如果未找到则可能返回null
 */
    KnowPostDetailRow findDetailById(@Param("id") Long id);

}
