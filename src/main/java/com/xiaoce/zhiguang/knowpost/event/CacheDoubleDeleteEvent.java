package com.xiaoce.zhiguang.knowpost.event;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.UUID;

/**
 * CacheDoubleDeleteEvent
 * <p>
 * 缓存延时双删事件
 *
 * @author 小策
 * @date 2026/2/6 20:59
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CacheDoubleDeleteEvent implements Serializable {
    /**
     * 缓存类型
     * "PUBLIC" - 代表公共缓存（feed:public:*）
     * "MINE"   - 代表个人缓存（feed:mine:userId:*）
     */
    private String type;

    /**
     * 用户ID
     * 如果 type 是 "PUBLIC"，这里传 null
     * 如果 type 是 "MINE"，这里传具体的 userId
     */
    private Long userId;

    /**
     * 唯一流水号
     * 作用：防止 Redis ZSet 将内容相同的消息去重（吞消息）。
     * 默认值：直接生成一个随机 UUID，不用业务层操心。
     */
    private String eventId = UUID.randomUUID().toString();

    public CacheDoubleDeleteEvent(String type, Long userId) {
        this.type = type;
        this.userId = userId;
    }
}
