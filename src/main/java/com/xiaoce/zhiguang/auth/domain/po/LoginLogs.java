package com.xiaoce.zhiguang.auth.domain.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.time.Instant;

/**
 * <p>
 * 登录日志表
 * </p>
 *
 * @author 小策
 * @since 2026-01-13
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("login_logs")
@Builder
@Schema(description = "登录日志实体对象")
public class LoginLogs implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "日志主键ID (自增)", example = "1001")
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description = "关联的用户ID (若登录失败可能为空)", example = "1745678901234567890")
    private Long userId;

    @Schema(description = "登录标识 (用户尝试使用的手机号/邮箱/账号)", example = "13800138000")
    private String identifier;

    @Schema(description = "登录渠道 (如: Web_Console, iOS_App)", example = "Web_Console")
    private String channel;

    @Schema(description = "登录来源IP", example = "192.168.1.10")
    private String ip;

    @Schema(description = "用户设备/浏览器信息 (User-Agent)", example = "Mozilla/5.0 (Windows NT 10.0; Win64; x64)...")
    private String userAgent;

    @Schema(description = "登录结果状态 (SUCCESS/FAIL)", example = "SUCCESS")
    private String status;

    @Schema(description = "日志记录时间")
    private Instant createdAt;
}