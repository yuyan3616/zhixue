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
 * 用户关注表
 * </p>
 *
 * @author 小策
 * @since 2026-01-26
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("following")
@Builder
public class Following implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键，雪花算法
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 关注者 (我)
     */
    private Long fromUserId;

    /**
     * 被关注者 (大V)
     */
    private Long toUserId;

    /**
     * 关系状态 (1:正常)
     */
    private Integer relStatus;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;


}
