package com.xiaoce.zhiguang.auth.authConfig;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import com.xiaoce.zhiguang.common.utils.PemUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;

/**
 * 认证相关 Bean 配置。
 * <p>
 * - `PasswordEncoder`：根据配置的 BCrypt 强度创建；
 * - `JwtEncoder/Decoder`：读取配置中的 RSA 私钥/公钥并构造 Nimbus 实现；
 * - JWK 使用 `keyId` 标识，供下游验证与密钥轮换。
 */
@Configuration
@RequiredArgsConstructor
@EnableConfigurationProperties(AuthProperties.class) // 读取配置
public class AuthConfig {

    private final AuthProperties authProperties;

    /**
     * 创建密码编码器（BCrypt）。
     *
     * @return 使用配置的强度构造的 {@link PasswordEncoder}。
     */
    @Bean
    public BCryptPasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(authProperties.getPassword().getBcryptStrength());
    }

    /**
     * 配置 JWT 编码器 (JwtEncoder)。
     * <p>
     * 这个 Bean 是负责“生产”Token 的核心组件。
     * 它将用户的 RSA 密钥对（公钥+私钥）封装成 JWK (JSON Web Key) 格式，
     * 并交给 Nimbus 库，用于后续生成带有数字签名的 JWT 字符串。
     *
     * @return 一个配置好的 JwtEncoder 实例，Spring 会自动将其注入到 AuthService 中使用。
     */
    @Bean
    public JwtEncoder jwtEncoder() {
        // 2. 获取配置信息：从 application.yml 对应的 AuthProperties 中拿到 JWT 相关的配置（比如文件路径、KeyId）
        AuthProperties.Jwt jwtProps = authProperties.getJwt();

        // 3. 读取私钥：利用你刚才写的 PemUtils 工具类，把 resources 下的 private.pem 文件读成 Java 能认的 RSAPrivateKey 对象
        // (注意：私钥是用来给 Token "盖章/签名" 的，绝对不能泄露)
        RSAPrivateKey privateKey = PemUtils.readPrivateKey(jwtProps.getPrivateKey());

        // 4. 读取公钥：利用 PemUtils 把 public.pem 读成 RSAPublicKey 对象
        // (注意：公钥是放在 Token 元数据里，或者分发给其他微服务用来 "验章" 的)
        RSAPublicKey publicKey = PemUtils.readPublicKey(jwtProps.getPublicKey());

        // 5. 构建 JWK (JSON Web Key) 对象：
        // JWK 是 JWT 标准中定义的一种密钥格式。这里我们用 Nimbus 库提供的 RSAKey 构建器。
        RSAKey jwk = new RSAKey.Builder(publicKey) // 必须传入公钥（标准要求）
                .privateKey(privateKey)            // 传入私钥（用于签名）
                .keyID(jwtProps.getKeyId())        // 设置 Key ID (kid)。这是一个编号，比如 "zhiguang"。
                // 当你有多个密钥轮换时，前端或资源服务器通过 kid 知道该用哪把钥匙验证。
                .build();

        // 6. 创建 JWKSource：
        // 把它理解为一个“密钥仓库”。ImmutableJWKSet 表示这个仓库里的钥匙是固定的，不可变的。
        // SecurityContext 是上下文泛型，表示这些钥匙是用于安全认证上下文的。
        JWKSource<SecurityContext> jwkSource = new ImmutableJWKSet<>(new JWKSet(jwk));

        // 7. 生成最终的编码器：
        // NimbusJwtEncoder 是 Spring Security 官方推荐的实现类。
        // 它持有上面的 jwkSource，当需要生成 Token 时，它会从 Source 里取出私钥进行加密签名。
        return new NimbusJwtEncoder(jwkSource);
    }

    /**
     * 配置 JWT 解码器 (JwtDecoder)。
     * <p>
     * 这个 Bean 是负责“验证”Token 的核心组件（相当于验票机）。
     * 当前端请求带着 Token 过来时，Spring Security 会调用这个 Decoder：
     * 1. 检查签名：用公钥解密签名部分，确保 Token 没被篡改（这是最关键的一步）。
     * 2. 检查有效期：看 Token 是否已过期 (exp)。
     * 3. 检查格式：看是不是标准的 JWT 格式。
     *
     * @return 一个配置好的 JwtDecoder 实例，Spring Security 的过滤器链 (SecurityFilterChain) 会自动使用它来拦截请求。
     */
    @Bean
    public JwtDecoder jwtDecoder() {
        // 2. 获取配置：拿到 JWT 相关的配置项（主要是公钥的路径）。
        AuthProperties.Jwt jwtProps = authProperties.getJwt();

        // 3. 读取公钥：利用 PemUtils 读取 public.pem 文件。
        // ⚠️ 重点注意：这里只需要“公钥”！
        // 因为解码器只需要验证 Token 是不是那是把私钥签发的，不需要知道私钥长什么样。
        // 这意味着你可以把这个 Decoder 的逻辑部署在任何微服务里，甚至是不受信任的边缘节点，非常安全。
        RSAPublicKey publicKey = PemUtils.readPublicKey(jwtProps.getPublicKey());

        // 4. 构建解码器：
        // NimbusJwtDecoder 是 Spring Security 提供的标准验证器。
        // .withPublicKey(publicKey)：告诉它“请用这把公钥去验证所有的签名”。
        // .build()：完成构建。
        return NimbusJwtDecoder.withPublicKey(publicKey).build();
    }

}
