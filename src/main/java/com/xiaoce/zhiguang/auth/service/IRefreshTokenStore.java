package com.xiaoce.zhiguang.auth.service;

import java.time.Duration;

/**
 * <p>
 *  刷新令牌存储相关的业务接口
 * <p>
 *
 * @author 小策
 * @date 2026/1/15
 * @description
 */
public interface IRefreshTokenStore {
    /**
     * 保存用户的刷新令牌(Refresh Token)
     * 该方法用于将用户ID、刷新令牌及其生存时间(TTL)存储到系统中
     *
     * @param userId 用户ID，用于标识哪个用户的刷新令牌
     * @param tokenId 刷新令牌Id
     * @param ttl 生存时间(Duration)，表示刷新令牌的有效期
     */
    void saveRefreshToken(Long userId , String tokenId, Duration ttl);
    /**
     * 验证刷新令牌的方法
     * @param userId 用户ID，用于标识需要验证令牌的用户
     * @param refreshToken 刷新令牌，需要验证的令牌字符串
     * 该方法用于验证用户提供的刷新令牌是否有效
     */
    boolean verifyRefreshToken(Long userId , String refreshToken);

    /**
     * 移除用户的刷新令牌
     * @param userId 用户ID，用于标识需要移除令牌的用户
     * @param tokenId 刷新令牌Id
     * 该方法用于将用户ID和刷新令牌从系统中移除，通常用于注销用户或令牌过期的情况
     */
    void removeRefreshToken(Long userId , String tokenId);

    /**
     * 移除用户的所有刷新令牌
     * @param userId 用户ID，用于标识需要移除所有令牌的用户
     * 该方法用于将用户ID对应的所有刷新令牌从系统中移除，通常用于注销用户或令牌过期的情况
     */

    void removeAllRefreshToken(Long userId );

}
