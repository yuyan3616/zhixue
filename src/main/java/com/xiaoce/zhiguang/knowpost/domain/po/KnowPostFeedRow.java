package com.xiaoce.zhiguang.knowpost.domain.po;

import lombok.Data;

import java.time.Instant;

/**
 * KnowPostFeedRow
 * <p>
 * TODO: 请在此处简要描述类的功能
 *
 * @author 小策
 * @date 2026/2/6 14:53
 */
@Data
public class KnowPostFeedRow {
    private Long id;
    private String title;
    private String description;
    private String tags;       // JSON 字符串
    private String imgUrls;    // JSON 字符串
    private String authorAvatar;
    private String authorNickname;
    private String authorTagJson; // 作者的领域标签 JSON
    private Instant publishTime;
    private Boolean isTop;
}
