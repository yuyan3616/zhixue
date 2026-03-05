package com.xiaoce.zhiguang.oss.domain.dto;
import jakarta.validation.constraints.NotBlank;
/**
 * StoragePresignRequest
 * <p>
 * 作用：前端（手机/网页）想传文件时，必须先填好这张“申请表”发给后端。
 * 后端根据这张表的内容，向阿里云/腾讯云申请一个“临时上传通行证”。
 *
 * @author 小策
 * @date 2026/1/20 13:26
 */
public record StoragePresignRequest(

        /**
         * 业务场景 (必填)
         * 作用：告诉后端这个文件是干嘛的，决定文件存到哪个文件夹。
         * 例如：
         * - "knowpost_avatar": 用户头像 -> 存入 /avatars 目录
         * - "knowpost_image": 文章配图 -> 存入 /posts 目录
         */
        @NotBlank(message = "业务场景不能为空")
        String scene,

        /**
         * 关联的帖子ID / 业务ID (必填)
         * 作用：标记这张图属于哪篇文章或哪个用户。
         * ⚠️ 重点：使用 String 类型而不是 Long，是为了防止前端浏览器处理超长数字时丢失精度（变乱码）。
         */
        @NotBlank(message = "业务ID不能为空")
        String postId,

        /**
         * 文件内容类型 (必填)
         * 作用：声明你要传什么格式的文件，用于安全检查。
         * 例如：
         * - "image/jpeg" (jpg图片)
         * - "image/png"  (png图片)
         * OSS 会校验实际上传的文件是否匹配这个类型，防止恶意文件混入。
         */
        @NotBlank(message = "文件类型不能为空")
        String contentType,

        /**
         * 文件后缀名 (选填)
         * 作用：文件的扩展名，用于生成最终的文件名。
         * 例如： "jpg", "png", "mp4"
         */
        String ext

) {
    // record 类不需要写 getter/setter/toString，Java 编译器会自动生成
}
