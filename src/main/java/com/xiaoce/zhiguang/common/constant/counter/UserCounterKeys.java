package com.xiaoce.zhiguang.common.constant.counter;

/**
 * UserCounterKeys
 * <p>
 * 作用：
 * 统一管理与【用户个人指标】相关的 Redis Key 命名规范。
 * 不同于文章的点赞数，这里存储的是用户的“被点赞数”、“关注数”、“粉丝数”等统计信息。
 *
 * @author 小策
 * @date 2026/1/22 14:38
 */
public class UserCounterKeys {
    // 私有构造，防止实例化
    private UserCounterKeys() {}

    /**
     * 生成【用户计数 SDS】的 Key。
     * 用于存储用户维度的聚合计数指标。
     * <p>
     * 对应存储内容：同样采用 CounterSchema 定义的紧凑二进制格式（4字节一个指标）。
     * 包含指标示例：
     * - index 1: 用户获赞总数 (total_likes_received)
     * - index 2: 用户粉丝数 (followers_count)
     * - index 3: 用户关注数 (following_count)
     * </p>
     *
     * 格式：ucnt:{userId}
     * 示例：ucnt:10086
     *
     * @param userId 用户ID
     * @return Redis String Key
     */
    public static String sdsKey(long userId) {
        // "ucnt" 代表 "User Count" (用户计数)
        // 这里没有加版本号（v1），如果是生产环境，建议也加上版本号以便迁移：ucnt:v1:{userId}
        return "ucnt:" + userId;
    }
}
