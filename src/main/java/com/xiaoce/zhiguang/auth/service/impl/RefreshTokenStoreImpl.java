package com.xiaoce.zhiguang.auth.service.impl;
import com.xiaoce.zhiguang.auth.service.IRefreshTokenStore;
import com.xiaoce.zhiguang.common.constant.Jwt.JwtRedisConstant;
import com.xiaoce.zhiguang.common.utils.RedisUtils;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang.ObjectUtils;
import org.springframework.data.redis.core.BoundValueOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import java.time.Duration;

/**
 * <p>
 * 刷新令牌存储相关的业务类
 * <p>
 *
 * @author 小策
 * @date 2026/1/15
 * @description
 */
@Component
@RequiredArgsConstructor
public class RefreshTokenStoreImpl implements IRefreshTokenStore {

    private final StringRedisTemplate redisTemplate;

/**
 * 保存刷新令牌(Refresh Token)的方法实现
 * 该方法用于将用户的刷新令牌存储起来，通常用于实现"记住我"功能或延长用户会话有效期
 *
 * @param userId 用户ID，用于标识哪个用户的刷新令牌
 * @param tokenId 刷新令牌字符串id
 * @param ttl 刷新令牌的有效期(Duration类型)，表示该令牌能持续有效的时间长度
 */
    @Override
    public void saveRefreshToken(Long userId, String tokenId, Duration ttl) {
    // 根据用户ID和刷新令牌构建Redis中的键 "auth:token:" + userId + ":" + tokenId
        String key = RedisUtils.buildTokenKey(JwtRedisConstant.TOKEN_PREFIX,userId, tokenId);
    // 创建Redis绑定值操作对象，用于操作Redis中的值
        BoundValueOperations<String, String> ops = redisTemplate.boundValueOps(key);
    // 将值"1"设置到Redis中，并指定过期时间为ttl
    // 这里存储"1"而不是refreshToken本身，可能是为了安全考虑，只存储令牌的标记
        ops.set("1" , ttl);
    }

/**
 * 验证刷新令牌的方法
 * @param userId 用户ID，用于标识特定用户的令牌
 * @param tokenId 刷新令牌id
 * @return 返回布尔值，如果令牌有效返回true，否则返回false
 */
    @Override
    public boolean verifyRefreshToken(Long userId, String tokenId) {
    // 根据用户ID和刷新令牌构建Redis中的键  "auth:token:" + userId + ":" + tokenId
        String key = RedisUtils.buildTokenKey(JwtRedisConstant.TOKEN_PREFIX,userId, tokenId);
    // 获取Redis中绑定到该键的值操作对象
        BoundValueOperations<String, String> ops = redisTemplate.boundValueOps(key);
    // 比较Redis中存储的值是否为"1"，如果是则返回true，否则返回false
        return ObjectUtils.equals("1" , ops.get());
    }

/**
 * 删除用户的指定刷新令牌
 * 该方法会根据用户ID和刷新令牌构建Redis键，然后从Redis中删除对应的令牌
 *
 * @param userId 用户ID，用于标识特定用户
 * @param tokenId 刷新令牌Id
 */
    @Override
    public void removeRefreshToken(Long userId, String tokenId) {
    // 根据用户ID和刷新令牌构建Redis键 "auth:token:" + userId + ":" + tokenId
        String key = RedisUtils.buildTokenKey(JwtRedisConstant.TOKEN_PREFIX,userId, tokenId);
    // 使用unlink命令从Redis中删除对应的键，这是一个异步删除操作
        redisTemplate.unlink(key);
    }

/**
 * 根据用户ID移除所有的刷新令牌
 * 该方法会删除与指定用户ID相关的所有Redis中的令牌键
 * @param userId 用户ID，用于标识需要删除令牌的用户
 */
    @Override
    public void removeAllRefreshToken(Long userId) {
    // 构建Redis键的匹配模式，格式为"TOKEN_PREFIX:userId:*"
        String pattern = String.format("%s%d:*", JwtRedisConstant.TOKEN_PREFIX, userId);
    // 获取所有匹配模式的键
        var keys = redisTemplate.keys(pattern);
    // 如果存在匹配的键，则批量删除这些键
        if (!keys.isEmpty()){
            redisTemplate.unlink(keys);
        }
    }
}
