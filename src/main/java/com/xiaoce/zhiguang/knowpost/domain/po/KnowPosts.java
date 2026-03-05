package com.xiaoce.zhiguang.knowpost.domain.po;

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
 * 知识库文章表
 * </p>
 *
 * @author 小策
 * @since 2026-01-20
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("know_posts")
@Builder
@Schema(description = "知识库文章实体对象")
public class KnowPosts implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "主键ID (雪花算法生成)", example = "1745678901234567890")
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;

    @Schema(description = "作者ID，关联 users.id", example = "1745678901234567800")
    private Long creatorId;

    @Schema(description = "主分类ID", example = "101")
    private Long tagId;

    @Schema(description = "标签数组 JSON", example = "[\"Java\", \"Spring\"]")
    private String tags;

    @Schema(description = "标题", example = "深入理解 Java 虚拟机")
    private String title;

    @Schema(description = "摘要", example = "本文详细介绍了 JVM 的内存模型...")
    private String description;

    @Schema(description = "文章内容OSS地址 (大字段分离)", example = "https://oss.zhiguang.com/posts/content/1.md")
    private String contentUrl;

    @Schema(description = "OSS Key", example = "posts/content/1.md")
    private String contentObjectKey;

    @Schema(description = "OSS ETag校验")
    private String contentEtag;

    @Schema(description = "正文大小 (字节)")
    private Long contentSize;
    @Schema(description = "正文SHA-256哈希（hex）")
    private String contentSha256;

    @Schema(description = "是否置顶 (0:否, 1:是)", example = "false")
    private Boolean isTop;

    @Schema(description = "类型 (image, text, video)", example = "text")
    private String type;

    @Schema(description = "状态: draft(草稿), auditing(审核中), published(已发布)", example = "published")
    private String status;

    @Schema(description = "可见性 (public/private)", example = "public")
    private String visible;

    @Schema(description = "图片列表 JSON", example = "[\"https://oss.../1.jpg\"]")
    private String imgUrls;

    @Schema(description = "视频地址")
    private String videoUrl;

    @Schema(description = "创建时间")
    private Instant createTime;

    @Schema(description = "更新时间")
    private Instant updateTime;

    @Schema(description = "发布时间")
    private Instant publishTime;
}