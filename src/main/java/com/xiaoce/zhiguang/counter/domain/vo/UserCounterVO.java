package com.xiaoce.zhiguang.counter.domain.vo;

/**
 * UserCounterVO
 * <p>
 * 用户关系计数的VO
 *
 * @author 小策
 * @date 2026/2/4 21:05
 */
public record UserCounterVO(
        long followings,
        long followers,
        long posts,
        long likedPosts,
        long favedPosts
) {

    // 1. 兜底的空对象工厂方法
    public static UserCounterVO empty() {
        return new UserCounterVO(0, 0, 0, 0, 0);
    }

    // 2. 普通静态工厂方法 (可选，Record 本身也是通过 new UserCounterVO(...) 创建)
    public static UserCounterVO of(long followings, long followers, long posts, long likedPosts, long favedPosts) {
        return new UserCounterVO(followings, followers, posts, likedPosts, favedPosts);
    }

    // 3. Builder 模式 (解决参数过多容易传错的问题)
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private long followings;
        private long followers;
        private long posts;
        private long likedPosts;
        private long favedPosts;

        public Builder followings(long followings) { this.followings = followings; return this; }
        public Builder followers(long followers) { this.followers = followers; return this; }
        public Builder posts(long posts) { this.posts = posts; return this; }
        public Builder likedPosts(long likedPosts) { this.likedPosts = likedPosts; return this; }
        public Builder favedPosts(long favedPosts) { this.favedPosts = favedPosts; return this; }

        public UserCounterVO build() {
            return new UserCounterVO(followings, followers, posts, likedPosts, favedPosts);
        }
    }
}
