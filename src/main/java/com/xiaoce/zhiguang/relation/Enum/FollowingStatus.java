package com.xiaoce.zhiguang.relation.Enum;

import lombok.Getter;

/**
 * FollowingType
 * <p>
 * TODO: 请在此处简要描述类的功能
 *
 * @author 小策
 * @date 2026/1/31 19:18
 */
@Getter
public enum FollowingStatus {
    FOLLOWING_CANCEL(0, "取消关注"),
    FOLLOWING_SUCCESS(1, "关注成功");

    private final int code;
    private final String desc;
    FollowingStatus(int code , String desc){
        this.code = code;
        this.desc = desc;
    }
}
