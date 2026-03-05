package com.xiaoce.zhiguang.knowpost.domain.po;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * KnowPostDetailRow
 * <p>
 * TODO: 请在此处简要描述类的功能
 *
 * @author 小策
 * @date 2026/2/6 14:52
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KnowPostDetailRow {
    private Long id;
    private Long creatorId;
    private String title;
    private String description;
    private String tags;        // JSON 字符串
    private String imgUrls;     // JSON 字符串
    private String contentUrl;
    private String contentEtag;
    private String contentSha256;
    private String authorAvatar;
    private String authorNickname;
    private String authorTagJson;
    private Instant publishTime;
    private Boolean isTop;
    private String visible;
    private String type;
    private String status;
}
