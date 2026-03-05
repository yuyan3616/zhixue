package com.xiaoce.zhiguang.auth.service;

import com.xiaoce.zhiguang.auth.domain.dto.*;
import com.xiaoce.zhiguang.auth.domain.vo.AuthResponse;
import com.xiaoce.zhiguang.auth.domain.vo.AuthUserResponse;
import com.xiaoce.zhiguang.auth.domain.vo.SendCodeResponse;
import com.xiaoce.zhiguang.auth.domain.vo.TokenResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

/**
 * <p>
 *
 * @author 小策
 * @date 2026/1/15
 * @description
 */
public interface IAuthService {

    SendCodeResponse sendCode(@Valid SendCodeRequest request);

    AuthResponse register(@Valid RegisterRequest request, ClientInfo clientInfo);


    AuthResponse login(@Valid LoginRequest request, ClientInfo httpRequest);

    void logout(@NotBlank(message = "刷新令牌不能为空") String refreshToken);

    TokenResponse refreshToken(@Valid TokenRefreshRequest request);

    AuthUserResponse me(Long userId);

    void resetPassword(@Valid PasswordResetRequest request);
}
