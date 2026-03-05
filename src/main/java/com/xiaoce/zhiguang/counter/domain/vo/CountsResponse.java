package com.xiaoce.zhiguang.counter.domain.vo;

import java.util.Map;

/**
 * CountsResponse
 * <p>
 * 计数响应体
 *
 * @author 小策
 * @date 2026/1/27 12:49
 */
public record CountsResponse(
        //实体类型
        String entityType,
        //实体ID
        String entityId,
        //计数结果
        Map<String, Long> counts
) {
    public static CountsResponse of( String entityType,String entityId,Map<String, Long> counts) {
        return new CountsResponse(entityType, entityId, counts);
    }
}
