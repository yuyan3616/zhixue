package com.xiaoce.zhiguang.common.constant.Kafka;

/**
 * Topic
 * <p>
 * kafka主题常量
 *
 * @author 小策
 * @date 2026/1/22 14:41
 */
public class KafkaTopic {
    private  KafkaTopic(){}
    public static final String EVENTS = "counter-events"; // 计数事件主题（点赞/收藏等增量）
    public static final String CANAL_OUTBOX = "canal-outbox"; // canal binlog 主题
    public static final String DELAY_MESSAGE = "delay-message"; // 延迟消息主题

}
