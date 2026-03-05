package com.xiaoce.zhiguang.knowpost.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.xiaoce.zhiguang.knowpost.domain.po.KnowPosts;
import com.xiaoce.zhiguang.knowpost.domain.vo.KnowPostDetailResponse;

import java.util.List;

/**
 * <p>
 * 知识库文章表 服务类
 * 知文（KnowPost）业务逻辑接口。
 * * 该接口负责处理文章从创建草稿、内容确认、元数据编辑到最终发布的全生命周期管理。
 * 采用了“先创建草稿，后异步/分步完善内容”的设计模式。
 *
 *
 * @author 小策
 * @since 2026-01-20
 */
public interface IKnowPostsService extends IService<KnowPosts> {
        /**
         * 创建一个文章草稿。
         * @param creatorId 创建者用户ID。
         * @return 返回新生成的文章唯一主键 ID。
         */
        long createDraft(long creatorId);

        /**
         * 确认并关联文章的实际内容文件。
         * 通常用于文件上传到对象存储（如 OSS/S3）后的回调或确认环节，将文件元数据与文章记录绑定。
         * @param creatorId 操作者ID（校验权限）。
         * @param id        文章ID。
         * @param objectKey 文件在对象存储中的路径或键值。
         * @param etag      文件的 ETag（通常为文件 MD5 摘要，用于一致性校验）。
         * @param size      文件大小（单位：字节）。
         * @param sha256    文件的 SHA256 校验码，确保内容完整安全性。
         */
        void confirmContent(long creatorId, long id, String objectKey, String etag, Long size, String sha256);

        /**
         * 更新文章的元数据信息。
         * @param creatorId   操作者ID。
         * @param id          文章ID。
         * @param title       文章标题。
         * @param tagId       主标签/分类ID。
         * @param tags        副标签列表（字符串集合）。
         * @param imgUrls     文章配图或插图的 URL 列表。
         * @param visible     可见性状态（如：PUBLIC-公开, PRIVATE-私密, FRIEND-好友可见）。
         * @param isTop       是否置顶。
         * @param description 文章摘要或简介。
         */
        void updateMetadata(long creatorId, long id, String title, Long tagId, List<String> tags, List<String> imgUrls, String visible, Boolean isTop, String description);

        /**
         * 正式发布文章。
         * 将文章状态从“草稿”或其他中间状态变更为“已发布”，使其对目标受众可见。
         * @param creatorId 操作者ID。
         * @param id        文章ID。
         */
        void publish(long creatorId, long id);

        /**
         * 更新文章的置顶状态。
         * @param creatorId 操作者ID。
         * @param id        文章ID。
         * @param isTop     true 表示置顶，false 表示取消置顶。
         */
        void updateTop(long creatorId, long id, boolean isTop);

        /**
         * 更新文章的可见性权限。
         * @param creatorId 操作者ID。
         * @param id        文章ID。
         * @param visible   可见性标识字符串。
         */
        void updateVisibility(long creatorId, long id, String visible);

        /**
         * 删除文章。
         * @param creatorId 操作者ID（通常需校验是否为作者或管理员）。
         * @param id        文章ID。
         */
        void delete(long creatorId, long id);

        /**
         * 获取文章详情。
         * @param id                  文章ID。
         * @param currentUserIdNullable 当前访问者的用户ID。如果为 null，表示匿名访问。
         * 用于判断当前用户是否有点赞、收藏该文章，或是否有权查看私密内容。
         * @return 包含文章全量信息的 DTO 响应对象。
         */
        KnowPostDetailResponse getDetail(long id, Long currentUserIdNullable);

}
