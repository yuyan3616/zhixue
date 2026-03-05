package com.xiaoce.zhiguang.counter.config;

import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.scheduling.annotation.EnableScheduling;
/**
 * CounterConfig
 * <p>
 * 职责：
 * 1. 开启定时任务支持，用于将内存/Redis 中的聚合计数定期刷写到数据库。
 * 2. 开启 Kafka 消息驱动支持，用于实现点赞、阅读量等高频计数的异步处理。
 * 3. 配置 Kafka 生产者模板，确保消息以统一的字符串格式传输。
 * @author 小策
 * @date 2026/1/22 13:32
 */
@Configuration
@EnableScheduling
@EnableKafka
public class CounterConfig {

    /**
     * 配置 Kafka 生产者工厂
     * 作用：定义如何创建 Kafka 生产者实例，指定 Key 和 Value 的序列化方式。
     * * @param properties Spring Boot 自动装配的 Kafka 属性配置（来自 application.yml）
     * @return 生产者工厂实例
     */
    @Bean
    public ProducerFactory<String, String> stringProducerFactory(KafkaProperties properties) {
        // 从 yml 配置文件中提取基础的生产者属性（如服务器地址、重试次数等）
        var props = properties.buildProducerProperties(null);

        // 显式指定使用 StringSerializer。
        // 理由：计数的 Topic 通常传输的是简单的 ID 或数值字符串，使用字符串序列化兼容性最好且性能高。
        return new DefaultKafkaProducerFactory<>(props, new StringSerializer(), new StringSerializer());
    }

    /**
     * 配置 Kafka 操作模板
     * 作用：这是 Spring 提供的顶层工具类，用于在代码中便捷地调用 kafkaTemplate.send(...) 发送消息。
     * * @param pf 上方配置的生产者工厂
     * @return KafkaTemplate 实例
     */
    @Bean
    public KafkaTemplate<String, String> stringKafkaTemplate(ProducerFactory<String, String> pf) {
        return new KafkaTemplate<>(pf);
    }

}
