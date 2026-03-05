package com.xiaoce.zhiguang.common.config.Es;

import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * Elasticsearch 配置属性类
 * <p>
 * 作用：通过 @ConfigurationProperties 注解，自动读取 application.yml 中
 * 以 "spring.elasticsearch" 为前缀的配置项，并映射为 Java 强类型对象。
 * 替代了传统的 @Value 注解，便于在 Service 层统一注入和管理。
 */
@Data
//启用这个需要再启动类上加注解@ConfigurationPropertiesScan(basePackages = "com.xiaoce.zhiguang.config")
@ConfigurationProperties(prefix = "spring.elasticsearch")
public class EsProperties {
    /**
     * 支持多个 ES 节点地址
     * 对应 yml: spring.elasticsearch.uris
     */
    private List<String> uris;

    /**
     * 由于配置文件里 xpack.security.enabled: false，所以不需要账号密码了
     * 对应 yml: spring.elasticsearch.username (可选)
     */
    private String username;

    /**
     * 对应 yml: spring.elasticsearch.password (可选)
     */
    private String password;

    /**
     * RAG 索引名来自 Spring AI 的配置
     * 使用 @Value 读取指定路径，若不存在则默认为空
     */
    @Value("${spring.ai.vectorstore.elasticsearch.index-name:}")
    private String index;

    /**
     * 兼容旧代码：返回第一个 URI 作为 host
     * @return 第一个节点地址，若列表为空则返回 null
     * getHost() 的逻辑就是：“别管我有多少个服务器，我先把排在第一个的那个拿出来，扔给旧代码用，骗它说我们就这一台。”
     */
    public String getHost() {
        return (uris == null || uris.isEmpty()) ? null : uris.get(0);
    }

}
