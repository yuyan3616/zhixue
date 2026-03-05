package com.xiaoce.zhiguang.relation.domain.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * <p>
 * 本地消息发件箱表
 * </p>
 *
 * @author 小策
 * @since 2026-01-26
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("outbox")
@Builder
public class Outbox implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 聚合根类型 (如: ORDER, USER)
     */
    private String aggregateType;

    /**
     * 聚合根ID (业务主键)
     */
    private Long aggregateId;

    /**
     * 事件类型 (如: OrderCreated)
     */
    private String type;

    /**
     * 消息体内容 (JSON格式)
     */
    private String payload;

    /**
     * 创建时间
     */
    private LocalDateTime createdAt;


}
