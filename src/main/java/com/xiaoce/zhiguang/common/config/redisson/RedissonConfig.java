package com.xiaoce.zhiguang.common.config.redisson;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.redisson.config.SingleServerConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RedissonConfig
 * <p>
 * Redisson 配置类，用于创建 Redisson 客户端实例
 *
 * @author 小策
 * @date 2026/1/24 13:30
 */
@Configuration
public class RedissonConfig {

    @Value("${counter.rebuild.lock.ttl-ms:5000}")
    private long lockTtlMs;
/**
 * 创建并配置Redisson客户端Bean
 * @param redisProperties Redis配置属性，包含主机、端口、密码等信息
 * @return 配置好的Redisson客户端实例
 */
    @Bean
    public RedissonClient redissonClient(RedisProperties redisProperties) {
    // 创建Redisson配置对象
        Config config = new Config();
    // 设置锁看门狗超时时间，单位为毫秒
        config.setLockWatchdogTimeout(lockTtlMs);
    // 构建Redis连接地址
        String address = "redis://" + redisProperties.getHost()+":"+redisProperties.getPort();
    // 配置单机Redis服务器
        SingleServerConfig single = config.useSingleServer().setAddress(address);
    // 检查是否设置了密码
        if (redisProperties.getPassword() != null || !redisProperties.getPassword().isEmpty()) { // 如果设置了密码
        // 设置Redis连接密码
            single.setPassword(redisProperties.getPassword());
        }
    // 设置Redis数据库索引
        single.setDatabase(redisProperties.getDatabase());
    // 创建并返回Redisson客户端实例
        return Redisson.create(config);

    }
}
