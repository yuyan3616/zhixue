package com.xiaoce.zhiguang.relation.Enum;

import lombok.Getter;

/**
 * RelationEventType
 * <p>
 * TODO: 请在此处简要描述类的功能
 *
 * @author 小策
 * @date 2026/2/5 15:19
 */
@Getter
public enum RelationEventType {
    FollowCreated("FollowCreated"),

    FollowCanceled("FollowCanceled");

    private final String desc;
    RelationEventType(String desc) {
        this.desc = desc;
    }

}
