package com.xiaoce.zhiguang.user.config;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import java.util.List;

/**
 * CorsConfig
 * <p>
 * 全局跨域配置类
 * 采用 Filter 方案，在请求进入 Servlet 之前处理 CORS，优先级高于 Spring Security
 * @author 小策
 * @date 2026/1/20 18:05
 */
@Configuration
public class CorsConfig {
    @Bean
    public FilterRegistrationBean<CorsFilter> corsFilterRegistration() {
        // 1. 创建 CORS 配置对象，用于定义具体的跨域规则
        CorsConfiguration config = new CorsConfiguration();

        // 允许的来源：使用 AllowedOriginPatterns 支持通配符，允许所有站点跨域请求
        // 注意：生产环境下建议设置为具体的域名，如 "https://www.zhiguang.com"
        config.setAllowedOriginPatterns(List.of("*"));

        // 允许的 HTTP 方法：必须包含 OPTIONS 用于处理预检请求，PATCH 用于局部更新
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));

        // 允许的请求头：允许前端在 Header 中携带 Authorization (存放 JWT) 和 Content-Type 等信息
        config.setAllowedHeaders(List.of("*"));

        // 是否允许携带凭证：若前端需要跨域发送 Cookie，此项必须为 true
        // 由于本项目目前将 Refresh Token 存在 localStorage，故设为 false 即可
        config.setAllowCredentials(false);

        // 预检请求的缓存时间：在此时间内（1小时），浏览器不再针对相同接口发送 OPTIONS 预检，提升性能
        config.setMaxAge(3600L);

        // 2. 配置配置源：将上述规则应用到具体的 URL 路径上
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();

        // 针对 Profile 模块及 Auth 模块等所有 API 接口开启跨域
        source.registerCorsConfiguration("/api/v1/**", config);

        // 3. 核心：创建 Filter 注册对象，并设置最高优先级
        FilterRegistrationBean<CorsFilter> bean = new FilterRegistrationBean<>(new CorsFilter(source));

        // 设置执行顺序为最高优先级（Ordered.HIGHEST_PRECEDENCE）
        // 确保跨域处理发生在 Spring Security 权限拦截之前，彻底解决预检请求被拦截的问题
        bean.setOrder(Ordered.HIGHEST_PRECEDENCE);

        return bean;
    }
}
