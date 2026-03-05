package com.xiaoce.zhiguang.auth.service;

import com.xiaoce.zhiguang.auth.domain.dto.VerificationCheckResult;
import com.xiaoce.zhiguang.common.enums.VerificationScene;

import java.time.Duration;

/**
 * @author 小策
 * @date 2026/1/14
 * @description 由于验证码业务代码较多，分成了存储发送两部分代码，后续集中实现验证码整体业务
 */
public interface IVerificationCodeStore {
        /**
         * 保存验证码。
         * @param scene       场景名称。
         * @param identifier  标识（手机号或邮箱）。
         * @param code        验证码字符串。
         * @param ttl         有效期。
         * @param maxAttempts 最大尝试次数。
         */
        void saveCode(String scene, String identifier, String code, Duration ttl, int maxAttempts);

        /**
         * 校验验证码。
         * @param scene      场景名称。
         * @param identifier 标识（手机号或邮箱）。
         * @param code       用户输入的验证码。
         * @return 校验结果，包含状态与尝试次数统计。
         */
        VerificationCheckResult verify(VerificationScene scene, String identifier, String code);

        /**
         * 使验证码失效（删除存储记录）。
         * @param scene      场景名称。
         * @param identifier 标识（手机号或邮箱）。
         */
        void invalidate(VerificationScene scene, String identifier);

}
