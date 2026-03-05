package com.xiaoce.zhiguang.auth.service.impl;

import com.xiaoce.zhiguang.auth.authConfig.AuthProperties;
import com.xiaoce.zhiguang.auth.service.IVerificationCodeSend;
import com.xiaoce.zhiguang.auth.service.IVerificationCodeStore;
import com.xiaoce.zhiguang.auth.domain.dto.SendCodeResult;
import com.xiaoce.zhiguang.auth.domain.dto.VerificationCheckResult;
import com.xiaoce.zhiguang.common.constant.Verification.VerificationCodeRedisConstant;
import com.xiaoce.zhiguang.common.enums.VerificationScene;
import com.xiaoce.zhiguang.common.exception.BusinessException;
import com.xiaoce.zhiguang.common.exception.ErrorCode;
import com.xiaoce.zhiguang.common.utils.RedisUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * @author 小策
 * @date 2026/1/14
 * @description 这里集中实现关于验证码相关业务
 */
@Service
@RequiredArgsConstructor
public class VerificationImpl {
        private final IVerificationCodeSend codeSend;
        private final IVerificationCodeStore codeStore;
        // 安全随机数生成器，用于生成随机验证码
        private static final SecureRandom  RANDOM = new SecureRandom();
        // 日期格式化器，用于生成验证码的过期时间
        private static final DateTimeFormatter DAY_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");
        // 验证码相关配置
        private final AuthProperties authProperties;

        private final StringRedisTemplate redisTemplate;

/**
 * 验证每日发送次数的方法
 * @param scene 验证场景，用于区分不同的验证类型
 * @param identifier 标识符，通常是手机号或邮箱等
 * @param limit 每日允许发送的最大次数限制
 */
    private void validDaySendCount(VerificationScene scene, String identifier, int limit) {
    // 如果限制次数小于等于0，则直接返回，不做限制
        if (limit <= 0) return;
    // 获取当前日期，并格式化为指定格式
        String data = DAY_FORMAT.format(LocalDate.now());
    // 构建Redis的key，包含场景、标识符和日期信息 "auth:code:count:"; +scene.name() + ":" + identifier + ":" + data
        String key = RedisUtils.buildVerificationKey(
                VerificationCodeRedisConstant.VERIFICATION_CODE_DAY_COUNT,
                scene.name(), identifier, data);
    // 使用Redis的increment操作增加计数器，并获取当前值
        Long count = redisTemplate.opsForValue().increment(key);
        // 如果计数器为null，则表示这是第一次发送验证码，设置过期时间为1天
        if (count != null && count == 1L) {
            redisTemplate.expire(key, Duration.ofDays(1));
        }
    // 如果计数器不为null且达到或超过限制次数，抛出业务异常
        if (count!=null && count >= limit){  // 检查是否超过每日发送限制
            throw new BusinessException(ErrorCode.BAD_REQUEST,"今日发送次数已达到上限");  // 超过限制则抛出异常
        }
    }
/**
 * 验证码发送间隔时间校验方法
 * @param scene 验证场景
 * @param identifier 标识符（如手机号、邮箱等）
 * @param sendInterval 发送间隔时间
 */
    private void validSendInterval(VerificationScene scene, String identifier, Duration sendInterval) {
    // 如果发送间隔时间为null、负数或0，则直接返回不做处理
        if (sendInterval == null || sendInterval.isNegative() || sendInterval.isZero()) {
            return;
        }
    // 构建Redis中存储上次发送时间的键 "auth:code:last:" + scene.name(): +identifier
        String key = RedisUtils.buildVerificationKey(
                VerificationCodeRedisConstant.VERIFICATION_CODE_LAST_PREFIX,
                scene.name(), identifier,null);
    // 从Redis中获取上次发送验证码存储的键，用来判断是否过了发送间隔
        String lastSendTimeStr = redisTemplate.opsForValue().get(key);
    // 如果上次发送时间存在，说明发送过于频繁，抛出业务异常
        if (StringUtils.hasText(lastSendTimeStr)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST,"验证码发送过于频繁");
        }
    // 在Redis中设置发送间隔时间，用于限制下次发送时间
        redisTemplate.opsForValue().set(key, "1", sendInterval);
    }

/**
 * 生成指定长度的数字验证码
 * @param codeLength 验证码的长度
 * @return 生成的数字验证码字符串
 */
    private String produceVerificationCode(int codeLength) {
    // 创建一个指定长度的StringBuilder对象
        StringBuilder builder = new StringBuilder(codeLength);
    // 循环生成指定位数的随机数字
        for (int i = 0; i < codeLength; i++) {
        // 生成0-9的随机数字并追加到builder中
            builder.append(RANDOM.nextInt(10));
        }
    // 将StringBuilder转换为字符串并返回
       return builder.toString();


    }

/**
 * 发送验证码的方法
 * @param scene 验证场景，用于区分不同的验证码使用场景
 * @param identifier 唯一标识符，通常是手机号或邮箱等
 * @return SendCodeResult 包含发送结果和相关信息
 * @throws BusinessException 当参数不合法或配置不正确时抛出
 */
    public SendCodeResult sendCode(VerificationScene scene, String identifier) {
    // 检查场景标识和唯一标识符是否为空
        if (scene == null || !StringUtils.hasText(identifier)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST,"场景标识或唯一标识符不能为空");
        }
    // 获取验证码配置信息
        AuthProperties.Verification properties = authProperties.getVerification();
    // 检查验证码配置是否存在
        if (properties == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST,"验证码配置不能为空");
        }
    // 验证发送间隔是否合法
        validSendInterval(scene,identifier,properties.getSendInterval());
    // 验证每日发送次数是否超限
        validDaySendCount(scene,identifier,properties.getDailyLimit());
    // 生成指定长度的验证码
        String code = produceVerificationCode(properties.getCodeLength());
    // 保存验证码到Redis存储系统
        codeStore.saveCode(scene.name(),identifier,code,properties.getTtl(),properties.getMaxAttempts());
    // 发送验证码
        codeSend.sendCode(scene.name(),identifier,code, (int) properties.getTtl().toMillis());
    // 返回发送结果
        return new SendCodeResult(identifier, scene, (int) properties.getTtl().toSeconds());
    }

/**
 * 验证方法，用于验证指定场景下的标识符和验证码是否匹配
 *
 * @param scene 验证场景，用于区分不同的验证场景
 * @param identifier 唯一标识符，用于标识需要验证的用户或设备
 * @param code 待验证的验证码
 * @return VerificationCheckResult 验证结果对象，包含验证是否成功等相关信息
 * @throws BusinessException 当场景标识、唯一标识符或验证码为空时抛出业务异常
 */
    public VerificationCheckResult verify(VerificationScene scene, String identifier, String code) {
    // 检查参数是否为空或无效
        if (scene == null || !StringUtils.hasText(identifier) || !StringUtils.hasText(code)) {
        // 如果参数无效，抛出业务异常，提示相关字段不能为空
            throw new BusinessException(ErrorCode.BAD_REQUEST,"场景标识、唯一标识符或验证码不能为空");
        }
    // 调用codeStore的verify方法进行实际验证，并返回验证结果
        return codeStore.verify(scene, identifier, code);
    }
/**
 * 使指定场景和标识符对应的验证码失效
 * @param scene 场景标识，用于区分不同的验证码使用场景
 * @param identifier 唯一标识符，通常用于标识用户或设备
 * @throws BusinessException 当场景标识或唯一标识符为空时抛出业务异常
 */
    public void invalidate(VerificationScene scene, String identifier) {
    // 检查参数有效性，如果场景标识为空或标识符无文本内容，则抛出业务异常
        if (scene == null || !StringUtils.hasText(identifier)){
            throw new BusinessException(ErrorCode.BAD_REQUEST,"场景标识或唯一标识符不能为空");
        }
    // 调用代码存储服务，使指定场景和标识符对应的验证码失效
        codeStore.invalidate(scene, identifier);
    }





}
