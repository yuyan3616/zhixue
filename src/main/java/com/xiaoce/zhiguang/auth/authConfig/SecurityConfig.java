package com.xiaoce.zhiguang.auth.authConfig;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;


@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {
    /**
     * 配置 Spring Security 的核心安全过滤链 (SecurityFilterChain)。
     * <p>
     * 这个方法定义了 HTTP 请求经过的一系列“安检关卡”。
     * 所有的请求在到达 Controller 之前，都必须先通过这里的配置。
     *
     * @param http Spring 提供的 HTTP 安全配置构建器
     * @return 构建好的安全过滤链
     */
    @Bean // 告诉 Spring：这是一个 Bean，请把它加入容器，用来接管网络安全
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // 1. 关闭 CSRF (跨站请求伪造) 保护
                // 为什么？因为 CSRF 攻击主要针对基于 Session/Cookie 的登录方式。
                // 我们使用 JWT (Token) 机制，不依赖 Cookie，所以可以安全地关闭它，否则会误拦截正常的 POST 请求。
                .csrf(AbstractHttpConfigurer::disable)

                // 2. 启用 CORS (跨域资源共享)
                // 为什么？你的前端 (比如 localhost:8080) 和后端 (localhost:8081) 端口不同。
                // 如果不开启这个，浏览器会阻止前端读取后端的响应数据。
                // 这里使用了 Customizer.withDefaults()，它会自动去找你写的 corsConfigurationSource()的Bean也就是下面的。
                .cors(Customizer.withDefaults())

                // 3. 设置会话策略为“无状态” (Stateless)
                // 为什么？这是 JWT 架构的核心！
                // 告诉服务器：“不要在内存里给用户创建 HttpSession，不要存 JSESSIONID。”
                // 服务器变成了“失忆”的，每次请求都必须带着 Token 来证明身份。
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

                // 4. 配置请求权限 (白名单机制)
                // 这里决定了哪些 URL 是公开的，哪些是需要查票的。
                .authorizeHttpRequests(auth -> auth
                        // A. 运维接口：健康检查 (/actuator/health) 允许任何人访问，方便监控服务状态
                        .requestMatchers("/actuator/health",
                                "/actuator/info",
                                "/doc.html",
                                "/webjars/**",
                                "/v3/api-docs/**"
                        ).permitAll()

                        // B. 业务公开接口：
                        // 首页 Feed 流：为了吸引新用户，不需要登录就能看
                        .requestMatchers("/api/v1/knowposts/feed").permitAll()

                        // 文章详情：允许匿名阅读 (注意：这里用了 * 通配符，匹配下一级路径)
                        .requestMatchers(org.springframework.http.HttpMethod.GET, "/api/v1/knowposts/detail/**").permitAll()

                        // RAG 问答流：允许匿名提问 (SSE 流式接口)
                        .requestMatchers(org.springframework.http.HttpMethod.GET, "/api/v1/knowposts/*/qa/stream").permitAll()

                        // C. 认证相关接口：
                        // 登录、注册、发验证码、重置密码。
                        // 这些必须公开！如果这些都被拦截了，用户就永远没法登录了。
                        .requestMatchers(
                                "/api/v1/auth/send-code",       // 发送验证码
                                "/api/v1/auth/register",        // 注册
                                "/api/v1/auth/login",           // 登录
                                "/api/v1/auth/token/refresh",   // 刷新 Token
                                "/api/v1/auth/logout",          // 退出登录
                                "/api/v1/auth/password/reset"   // 重置密码
                        ).permitAll()

                        // D. 兜底规则：
                        // 除了上面列出来的“白名单”，其他所有请求 (anyRequest) 都必须“已认证” (authenticated)。
                        // 也就是说，必须头部带着合法的 Token 才能通过。
                        .anyRequest().authenticated()
                )

                // 5. 开启 OAuth2 资源服务器 (JWT 模式)
                // 这一步最关键！它把“安检门”连上了你之前写的“验票机” (JwtDecoder)。
                // 当请求过来时，Spring Security 会自动提取 Header 里的 Bearer Token，
                // 并调用 JwtDecoder 进行验签、检查过期时间。如果验证通过，就放行。
                .oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults()));

        // 构建并返回这个过滤链
        return http.build();

    }
    /**
     * 配置跨域资源共享 (CORS) 规则。
     * <p>
     * 这里的配置就像是给浏览器保安的一份“放行说明书”。
     * 如果没有这个 Bean，前端访问后端接口时，浏览器会直接报 "CORS error" 错误。
     *
     * @return 返回一个配置源对象，Spring Security 会拿着它去判断请求是否允许。
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        // 2. 创建一个“规则单” (Configuration)
        CorsConfiguration configuration = new CorsConfiguration();

        // 3. 设置“允许谁来访问” (Allowed Origins)
        // List.of("*") 表示：任何人！
        // 比如你的前端在 localhost:8080，或者别人的前端在 baidu.com，都能访问你。
        // ⚠️ 注意：开发阶段为了方便用 "*"，但在实际上线时，这里应该填你自己前端的域名，比如 "https://www.zhiguang.com"。
        configuration.setAllowedOrigins(List.of("*"));

        // 4. 设置“允许做什么操作” (Allowed Methods)
        // 浏览器很谨慎，它会问：“允许只读吗？允许修改吗？”
        // GET: 查数据；POST: 提交数据；PUT: 修改数据；DELETE: 删除数据。
        // OPTIONS: 这是一个特殊的“预检”请求。浏览器在正式干活前，会先发一个 OPTIONS 请求问问服务器：“我能连你吗？”。
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));

        // 5. 设置“允许带什么东西进来” (Allowed Headers)
        // 前端请求头里可能带着各种信息，这里规定哪些是被允许的。
        // Authorization: 最重要！因为我们要带 Token（身份令牌）。
        // Content-Type: 告诉服务器我发给你的是 JSON 还是图片。
        // X-Requested-With: 也就是 Ajax 请求的标志。
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Requested-With"));

        // 6. 设置“是否允许携带凭证” (Allow Credentials)
        // 凭证通常指 Cookie。
        // 因为我们用的是 JWT (Token) 放在 Header 里，不依赖 Cookie，所以这里设为 false。
        // ⚠️ 知识点：如果上面 AllowedOrigins 是 "*"，这里必须是 false，否则浏览器会报错。
        configuration.setAllowCredentials(false);

        // 7. 创建一个“路径映射器” (UrlBased...)
        // 上面的 configuration 只是规则，现在要决定这些规则用在哪里。
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();

        // 8. 注册规则
        // "/**" 表示：我的后端里，所有的接口（比如 /login, /user, /post...）全部都遵守上面的规则。
        source.registerCorsConfiguration("/**", configuration);

        // 9. 把配置好的源返回回去
        return source;
    }
}
