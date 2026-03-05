package com.xiaoce.zhiguang.knowpost.manager;

import com.baomidou.mybatisplus.extension.service.IService;
import com.xiaoce.zhiguang.knowpost.domain.po.KnowPostFeedRow;
import com.xiaoce.zhiguang.knowpost.domain.po.KnowPosts;

import java.util.List;

/**
 * KnowPostManager
 * <p>
 * TODO: 请在此处简要描述类的功能
 *
 * @author 小策
 * @date 2026/2/14 21:56
 */
public interface KnowPostManager extends IService<KnowPosts> {

    /**
    * 查询固定数量的知识帖子信息(不包含作者信息)
    * @param limit 每页显示的记录数，限制返回结果的最大数量
    * @param offset 偏移量，用于分页查询，表示从第几条记录开始查询
    * @return 返回一个包含KnowPosts对象的列表，查询结果按照指定数量和偏移量返回
    */
     List<KnowPosts> queryFixedLimitKnowPostsInfo(int limit, int offset);
        /**
        * 查询包含用户信息的知识帖子信息列表
        * @param limit 每页显示的记录数，限制返回结果的最大数量
        * @param offset 偏移量，用于分页查询，表示从第几条记录开始查询
        * @return 返回一个包含KnowPostFeedRow对象的列表，查询结果按照指定数量和偏移量返回
        */
     List<KnowPostFeedRow> queryKnowPostsContainUserInfo(int limit, int offset);

}
