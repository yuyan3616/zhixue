package com.xiaoce.zhiguang.cache.config;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.xiaoce.zhiguang.knowpost.domain.vo.FeedPageResponse;
import com.xiaoce.zhiguang.knowpost.domain.vo.KnowPostDetailResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * CacheConfig
 * <p>
 * 缓存配置类
 *
 * @author 小策
 * @date 2026/1/22 18:43
 */
@Configuration

public class CacheConfig {

    /**
     * Bean 1: 【公共信息流】缓存容器
     * 场景：用于存放广场页、推荐页的分页数据。这类数据访问量大，但时效性要求高。
     * @param props Spring 自动注入的配置属性对象 (对应 application.yml 中的 cache.*)
     * @return 返回一个构建好的 Caffeine 缓存实例
     */
    @Bean("feedPublicCache") // 将返回值注册为 Bean，名字叫 "feedPublicCache"
    public Cache<String, FeedPageResponse> feedPublicCache(CacheProperties props) {
        // 使用 Builder 模式构建缓存
        return Caffeine.newBuilder()
                // 1. 设置最大容量 (空间限制)
                // 从配置 props.l2.publicCfg.maxSize 读取 (例如 1000 条)。
                // 原理：当缓存条目数达到上限时，基于 W-TinyLFU 算法自动淘汰最不常用的数据，防止 OOM。
                .maximumSize(props.getL2().getPublicCfg().getMaxSize())
                // 2. 设置写入后过期时间 (时间限制)
                // 从配置 props.l2.publicCfg.ttlSeconds 读取 (例如 15 秒)。
                // 原理：数据写入后开始倒计时，超时后自动失效，保证用户不会长时间看到旧数据。
                .expireAfterWrite(Duration.ofSeconds(props.getL2().getPublicCfg().getTtlSeconds()))
                // 3. 记录缓存命中率等统计信息 (可选，开发调试时很有用，生产环境视情况开启)
                .recordStats()
                // 4. 正式创建对象
                .build();
    }

    /**
     * Bean 2: 【我的信息流】缓存容器
     * 场景：用于存放个人主页、由于数据私密性强，通常 TTL 较短，容量根据活跃用户数预估。
     */
    @Bean("feedMineCache") // 注册为 Bean，名字叫 "feedMineCache"
    public Cache<String, FeedPageResponse> feedMineCache(CacheProperties props) {
        return Caffeine.newBuilder()
                // 配置逻辑同上，但读取的是 MineCfg (个人流) 的配置项
                // 这样实现了不同业务场景的隔离：广场流可以存久点，个人流可以存短点。
                .maximumSize(props.getL2().getMineCfg().getMaxSize())
                .expireAfterWrite(Duration.ofSeconds(props.getL2().getMineCfg().getTtlSeconds()))
                .build();
    }
    /**
     * 知文详情本地缓存。
     *
     * <p>键为 knowpost:detail:{id}:v{version}，值为 {@link KnowPostDetailResponse}。</p>
     */
    @Bean("knowPostDetailCache")
    public Cache<String, KnowPostDetailResponse> knowPostDetailCache(CacheProperties props) {
        return Caffeine.newBuilder()
                .maximumSize(props.getL2().getDetailCfg().getMaxSize())
                .expireAfterWrite(Duration.ofSeconds(props.getL2().getDetailCfg().getTtlSeconds()))
                .build();
    }
}
