package com.xiaoce.zhiguang.search.service;

import com.xiaoce.zhiguang.search.domain.vo.SearchResponse;
import com.xiaoce.zhiguang.search.domain.vo.SuggestResponse;

/**
 * ISearchService
 * <p>
 * 搜索服务接口：封装检索与联想能力，供控制器调用。
 *
 * @author 小策
 * @date 2026/2/17 10:59
 */

public interface ISearchService {
    /**
     * 关键词检索。
     * @param q 关键词
     * @param size 返回条数
     * @param tagsCsv 标签过滤（CSV）
     * @param after 游标（Base64URL）
     * @param currentUserIdNullable 当前用户ID（可空）
     */
    SearchResponse search(String q, int size, String tagsCsv, String after, Long currentUserIdNullable);
    /**
     * 联想建议（Completion Suggester）。
     * @param prefix 前缀
     * @param size 返回条数
     */
    SuggestResponse suggest(String prefix, int size);
}
