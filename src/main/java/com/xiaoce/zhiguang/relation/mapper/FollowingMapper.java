package com.xiaoce.zhiguang.relation.mapper;

import com.xiaoce.zhiguang.relation.domain.po.Following;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;

import java.util.Map;

/**
 * <p>
 * 用户关注表 Mapper 接口
 * </p>
 *
 * @author 小策
 * @since 2026-01-26
 */
public interface FollowingMapper extends BaseMapper<Following> {

    Map<Long, Map<String, Object>> listFollowingRows(@Param("fromUserId") long fromUserId,
                                                     @Param("limit") int limit,
                                                     @Param("offset") int offset);
}
