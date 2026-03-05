package com.xiaoce.zhiguang.relation.Enum;

import lombok.Getter;

/**
 * UserCounterType
 * <p>
 * 对应 Redis 中存储的二进制数组结构。
 * 假设每个计数器占用 4 个字节 (Int32)。
 * @author 小策
 * @date 2026/1/31 16:30
 */
@Getter
public enum UserCounterType {

    /** 关注数 (index=1, 占用字节 0-3) */
    FOLLOWING(1, "关注数"),

    /** 粉丝数 (index=2, 占用字节 4-7) */
    FOLLOWER(2, "粉丝数"),

    /** (扩展示例) 获赞数 (index=3, 占用字节 8-11) */
    LIKED_COUNT(3, "获赞数");


    private final int index;
    private final String desc;

    // 每个计数器占用的字节数 (固定为 4)
    private static final int BYTE_WIDTH = 4;

    UserCounterType(int index, String desc) {
        this.index = index;
        this.desc = desc;
    }
    /**
     * 获取在 Redis 二进制数组中的起始字节偏移量。
     * 逻辑：(index - 1) * 4
     */
    public int getByteOffset() {
        return (this.index - 1) * BYTE_WIDTH;
    }
}
