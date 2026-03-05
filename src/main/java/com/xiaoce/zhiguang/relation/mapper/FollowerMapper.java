package com.xiaoce.zhiguang.relation.mapper;

import com.xiaoce.zhiguang.relation.domain.po.Follower;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;

import java.util.Map;

/**
 * <p>
 * 用户粉丝表 Mapper 接口
 * </p>
 *
 * @author 小策
 * @since 2026-01-26
 */
public interface FollowerMapper extends BaseMapper<Follower> {

    Map<Long, Map<String, Object>> listFollowerRows(@Param("toUserId") long toUserId,
                                                    @Param("limit") int limit,
                                                    @Param("offset") int offset);
}
