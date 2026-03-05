package com.xiaoce.zhiguang.auth.service.impl;

import com.xiaoce.zhiguang.auth.service.IVerificationCodeStore;
import com.xiaoce.zhiguang.auth.domain.dto.VerificationCheckResult;
import com.xiaoce.zhiguang.common.constant.Verification.VerificationCodeRedisConstant;
import com.xiaoce.zhiguang.common.enums.VerificationCodeStatus;
import com.xiaoce.zhiguang.common.enums.VerificationScene;
import com.xiaoce.zhiguang.common.utils.RedisUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.BoundHashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.Objects;

/**
 * @author 小策
 * @date 2026/1/14
 * @description 由于验证码业务代码较多，分成了存储发送两部分代码，后续集中实现验证码整体业务
 * 使用Hash结构保存code，attempts，maxAttempts，TTL等，校验时支持尝试技术与错误状态返回
 * 成功后删除防止复用
 */
@RequiredArgsConstructor
@Component
public class VerificationCodeStoreImpl implements IVerificationCodeStore {

    private final StringRedisTemplate redisTemplate;


/**
 * 将字符串转换为整数，提供默认值处理机制
 * @param value 要转换的字符串
 * @param defaultValue 当转换失败时的默认返回值
 * @return 转换后的整数，如果转换失败则返回默认值
 */
    public int parseInt(String value , int defaultValue){
    // 检查输入字符串是否为null
        if (value == null){
            return defaultValue;
        }else {
            try {
            // 尝试将字符串转换为整数
                return Integer.parseInt(value);
            } catch (NumberFormatException e) {
            // 捕获数字格式异常，返回默认值
                return defaultValue;
            }
        }
    }

/**
 * 保存验证码的方法
 * @param scene 场景标识，用于区分不同的代码使用场景
 * @param identifier 代码的唯一标识符，用于区分同一场景下的不同代码
 * @param code 需要保存的代码内容
 * @param ttl 代码的生存时间(Time To Live)，表示代码的有效期
 * @param maxAttempts 最大尝试次数，表示允许的最大访问或执行次数
 */
    @Override
    public void saveCode(String scene, String identifier, String code, Duration ttl, int maxAttempts) {
        // 根据场景和标识符构建Redis中的键 "auth:code："+scene+":"+identifier
        String key = RedisUtils.buildVerificationKey(VerificationCodeRedisConstant.VERIFICATION_CODE_PREFIX,scene, identifier,null);
        // 获取Redis哈希操作对象，用于操作哈希数据结构
        BoundHashOperations<String, String, String> ops = redisTemplate.boundHashOps(key);
        // 将代码内容存入哈希结构中
        ops.put(VerificationCodeRedisConstant.FIELD_CODE, code);
        // 初始化尝试次数为0,方便后续的校验逻辑
        ops.put(VerificationCodeRedisConstant.FIELD_ATTEMPTS, "0");
        // 设置最大尝试次数
        ops.put(VerificationCodeRedisConstant.FIELD_MAX_ATTEMPTS, String.valueOf(maxAttempts));
        // 设置代码的生存时间
        ops.expire(ttl);
    }

/**
 * 验证方法，用于验证指定的场景、标识符和验证码
 *
 * @param scene 验证场景，用于区分不同的验证场景
 * @param identifier 需要验证的标识符，如手机号、邮箱等
 * @param code 用户输入的验证码
 * @return VerificationCheckResult 验证结果，包含验证是否成功及相关信息
 */
    @Override
    public VerificationCheckResult verify(VerificationScene scene, String identifier, String code) {
      // 根据场景和标识符构建Redis中的键 "auth:code："+scene+":"+identifier
        String key = RedisUtils.buildVerificationKey(VerificationCodeRedisConstant.VERIFICATION_CODE_PREFIX,scene.name(), identifier,null);
      // 获取Redis中存储的验证码相关数据
      BoundHashOperations<String, String, String> ops = redisTemplate.boundHashOps(key);
      // 从Redis中获取所有验证码相关数据
        Map<String, String> data = ops.entries();
      // 如果数据为空，说明验证码已过期
        if (Objects.isNull(data)){
            return new VerificationCheckResult(VerificationCodeStatus.EXPIRED,0,0);
        }
      // 获取存储的验证码
        String verificationCode = data.get(VerificationCodeRedisConstant.FIELD_CODE);
      // 获取当前尝试次数，默认为0
        int attempts  = parseInt(data.get(VerificationCodeRedisConstant.FIELD_ATTEMPTS) , 0);
      // 获取最大尝试次数，默认为5
        int maxAttempts  = parseInt(data.get(VerificationCodeRedisConstant.FIELD_MAX_ATTEMPTS), 5);
      // 如果尝试次数超过最大尝试次数，返回过于频繁的错误
        if (attempts >= maxAttempts){
            return new VerificationCheckResult(VerificationCodeStatus.TOO_FREQUENT,attempts,maxAttempts);
        }
      // 如果验证码匹配成功，删除Redis中的数据并返回验证成功的结果
        if (verificationCode.equals(code)){
            redisTemplate.unlink(key);
            return new VerificationCheckResult(VerificationCodeStatus.VALID,attempts,maxAttempts);
        }
      // 增加尝试次数
        attempts = attempts + 1;
      // 如果增加后的尝试次数达到最大尝试次数，设置30分钟过期时间并返回过于频繁的错误
        if (attempts >= maxAttempts){
            ops.expire(Duration.ofMinutes(30));
            return new VerificationCheckResult(VerificationCodeStatus.TOO_FREQUENT,attempts,maxAttempts);
        }
      // 返回验证失败的结果
        return new VerificationCheckResult(VerificationCodeStatus.INVALID,attempts,maxAttempts);
    }


/**
 * 使缓存失效的方法
 * 根据场景标识符和唯一标识符构建缓存键，并从Redis中删除对应的缓存数据
 *
 * @param scene 缓存场景，用于区分不同的缓存命名空间
 * @param identifier 唯一标识符，用于在同一场景下区分不同的缓存项
 */
    @Override
    public void invalidate(VerificationScene scene, String identifier) {
    // 根据场景和标识符构建Redis的键 "auth:code："+scene+":"+identifier
        String key = RedisUtils.buildVerificationKey(VerificationCodeRedisConstant.VERIFICATION_CODE_PREFIX,scene.name(), identifier,null);
    // 使用unlink命令从Redis中删除指定的键，此命令是异步执行的，性能优于del命令
        redisTemplate.unlink(key);
    }
}
