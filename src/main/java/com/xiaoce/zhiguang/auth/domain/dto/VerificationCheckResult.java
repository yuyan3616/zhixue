package com.xiaoce.zhiguang.auth.domain.dto;

import com.xiaoce.zhiguang.common.enums.VerificationCodeStatus;

public record VerificationCheckResult(VerificationCodeStatus status,
                                      int attemptCount,
                                      int maxAttemptCount
) {
   public boolean isValid(){
    return status == VerificationCodeStatus.VALID;
   }

}
