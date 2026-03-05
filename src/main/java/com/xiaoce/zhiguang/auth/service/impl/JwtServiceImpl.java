package com.xiaoce.zhiguang.auth.service.impl;

import com.xiaoce.zhiguang.auth.authConfig.AuthProperties;
import com.xiaoce.zhiguang.auth.domain.dto.TokenPair;
import com.xiaoce.zhiguang.common.constant.Jwt.TokenConstant;
import com.xiaoce.zhiguang.user.domain.po.Users;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * <p>
 *  签发令牌，解码JWT，提取用户Id，令牌类型和令牌ID
 * <p>
 *
 * @author 小策
 * @date 2026/1/15
 * @description
 */
@Service
@RequiredArgsConstructor
public class JwtServiceImpl {

    /**
     * JWT编码器，用于生成JWT令牌
     */
    private final JwtEncoder jwtEncoder;
    /**
     * JWT解码器，用于解析和验证JWT令牌
     */
    private final JwtDecoder jwtDecoder;
    /**
     * 认证相关属性配置类，包含JWT和其他认证相关的配置信息
     */
    private final AuthProperties properties;
    /**
     * 使用系统UTC时钟作为时间基准，用于JWT的生成和验证
     */
    private final Clock clock = Clock.systemUTC();

/**
 * 生成刷新令牌(Refresh Token)的方法
 * @param refreshTokenId 刷新令牌的唯一标识符
 * @param user 用户对象，包含用户相关信息
 * @param issueAt 令牌签发时间
 * @param accessExpiresAt 令牌过期时间
 * @return 生成的JWT刷新令牌字符串
 */
    private String generateRefreshToken(String refreshTokenId, Users user, Instant issueAt, Instant accessExpiresAt) {
    // 使用JwtClaimsSet构建器创建JWT声明集合
        JwtClaimsSet claims = JwtClaimsSet.builder()
            // 设置签发者
                .issuer(properties.getJwt().getIssuer())
            // 设置签发时间
                .issuedAt(issueAt)
            // 设置过期时间
                .expiresAt(accessExpiresAt)
            // 设置主题(用户ID)
                .subject(String.valueOf(user.getId()))
            // 设置令牌ID
                .id(refreshTokenId)
            // 设置令牌类型声明为"refresh"
                .claim(TokenConstant.CLAIM_TOKEN_TYPE, "refresh")
            // 设置用户ID声明
                .claim(TokenConstant.CLAIM_USER_ID, user.getId())
            // 构建JWT声明集合
                .build();
    // 使用JWT编码器将声明集合编码为JWT令牌，并返回令牌值
        return jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }

/**
 * 生成访问令牌的方法
 * @param accessTokenId 访问令牌的唯一标识符
 * @param user 用户对象，包含用户相关信息
 * @param issueAt 令牌签发时间
 * @param accessExpiresAt 令牌过期时间
 * @param tokenType 令牌类型
 * @return 生成的JWT令牌字符串
 */
    private String generateAccessToken(String accessTokenId, Users user, Instant issueAt, Instant accessExpiresAt, String tokenType) {
    // 构建JWT声明集合
        JwtClaimsSet claims = JwtClaimsSet.builder()
            // 设置签发者
                .issuer(properties.getJwt().getIssuer())
            // 设置签发时间
                .issuedAt(issueAt)
            // 设置过期时间
                .expiresAt(accessExpiresAt)
            // 这张证是谁的？(Subject)
            // 标准字段，通常放 User ID。告诉系统“拿证的人是 ID 为 10086 的用户”。
                .subject(String.valueOf(user.getId()))
            // 【证件编号】这张证的唯一流水号 (JWT ID / jti)
            // 防止重放攻击，或者用来做黑名单（比如这张证丢了，按编号挂失）。
                .id(accessTokenId)
            // --- 下面是“自定义格子” (Custom Claims) ---
            // 标准表格里没有这些格子，是我们自己画上去的。
            // 设置令牌类型声明
            // 防止黑客拿 Refresh Token 当 Access Token 用。
                .claim(TokenConstant.CLAIM_TOKEN_TYPE, tokenType)
            // 设置用户ID声明
            // 再存一次 User ID (为了业务方便取用)
                .claim(TokenConstant.CLAIM_USER_ID, user.getId())
            // 设置用户昵称声明
           //存入昵称这样前端拿到 Token 就能直接显示“欢迎，小策”，不用查数据库。
                .claim("nickname", user.getNickname())
            // 构建完成声明集合
                .build();
    // 使用JWT编码器对声明进行编码，并获取令牌值返回
        return jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }


    /**
 * 为用户颁发访问令牌和刷新令牌对
 * @param user 用户对象，包含用户相关信息
 * @return TokenPair 包含访问令牌和刷新令牌的对象
 */
    public TokenPair issueTokenPair(Users user){
    // 生成刷新令牌的唯一标识符
        String refreshTokenId = UUID.randomUUID().toString();
    // 生成访问令牌的唯一标识符
        String accessTokenId = UUID.randomUUID().toString();
    // 获取当前时间作为令牌颁发时间
        Instant issueAt = Instant.now(clock);
    // 计算访问令牌的过期时间（基于配置的TTL）
        Instant accessExpiresAt = issueAt.plus(properties.getJwt().getAccessTokenTtl());
    // 计算刷新令牌的过期时间（基于配置的TTL）
        Instant refreshExpiresAt = issueAt.plus(properties.getJwt().getRefreshTokenTtl());
    // 生成访问令牌
        String accessToken = generateAccessToken(accessTokenId, user, issueAt, accessExpiresAt, "access");
    // 生成刷新令牌
        String refreshToken = generateRefreshToken(refreshTokenId, user, issueAt, accessExpiresAt);
    // 创建并返回包含令牌信息的TokenPair对象
        return new TokenPair(accessToken, accessExpiresAt, refreshToken, refreshExpiresAt, refreshTokenId);
    }
    /**
     * 解码 JWT
     *
     * @param token JWT 字符串。
     * @return 解析后的 JWT 对象。
     */
    public Jwt decode(String token) {
        return jwtDecoder.decode(token);
    }
    /**
     * 从JWT令牌中提取用户ID
     * @param jwt JWT令牌对象
     * @return 用户ID的长整型表示
     * @throws IllegalArgumentException 当用户ID格式不合法时抛出
     */
    public Long extractUserId(Jwt jwt){
        // 从JWT声明中获取用户ID的声明值
        Object claim = jwt.getClaims().get(TokenConstant.CLAIM_USER_ID);
        //instanceof：“我不确定你到底是个什么东西，如果是 XX 类型，我就把你当 XX 用。”
        if (claim instanceof Number number) {
            return number.longValue();
        } else if (claim instanceof String string) {
            return Long.parseLong(string);
        }
        throw new IllegalArgumentException("用户id不合法");
    }
/**
 * 获取JWT令牌类型的方法
 * @param jwt JWT对象，包含令牌的声明信息
 * @return 返回令牌类型字符串，如果声明不存在则返回空格
 */
    public String extractTokenType(Jwt jwt){
    // 从JWT声明中获取令牌类型
    // TokenConstant.CLAIM_TOKEN_TYPE 是声明的常量键
        Object claim = jwt.getClaims().get(TokenConstant.CLAIM_TOKEN_TYPE);
        return claim == null ? " " : claim.toString();
    }
/**
 * 从JWT中提取令牌ID的方法
 * @param jwt JWT对象，包含令牌的声明信息
 * @return 令牌ID的字符串表示
 */
    public String extractTokenId(Jwt jwt){
       return jwt.getId();
    }


}
