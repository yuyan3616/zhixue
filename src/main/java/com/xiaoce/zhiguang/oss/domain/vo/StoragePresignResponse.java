package com.xiaoce.zhiguang.oss.domain.vo;

import java.util.Map;

/**
 * StoragePresignResponse
 * <p>
 *作用：这是后端“管家”审核完“申请表”后，开具的“临时通行证”。
 * 前端拿到它，就有了直接往云仓库（OSS）塞东西的权限。
 * @author 小策
 * @date 2026/1/20 13:30
 */
public record StoragePresignResponse(
        /**
         * 文件在云端的存储 Key (门牌号)
         * 作用：文件上传成功后，它在云仓库里的唯一名字。
         * 例如："posts/2023/10/01/uuid_image.jpg"
         * ⚠️ 重要：前端上传完成后，需要把这个 Key 存到数据库里，以后就靠它找图片。
         */
        String objectKey,

        /**
         * 预签名上传地址 (专用通道)
         * 作用：这是一个带了“加密签名”的长链接。
         * 前端不需要知道账号密码，直接往这个 URL 发送 PUT 请求，就能把文件传上去。
         */
        String putUrl,

        /**
         * 必须携带的请求头 (暗号)
         * 作用：OSS 厂商有时要求上传时必须带上特定的 Header。
         * 例如：{"Content-Type": "image/png"}
         * 前端在发起 HTTP 请求时，要把这些键值对放到 Header 里，否则 OSS 会拒收。
         */
        Map<String, String> headers,

        /**
         * 通行证有效期 (秒)
         * 作用：这个 URL 不是永久有效的。
         * 比如 300 (5分钟)。如果用户在页面上发呆 10 分钟才点上传，这个链接就失效了，需要重新申请。
         */
        int expiresIn
) {
}
