package com.xiaoce.zhiguang.auth.controller;

import com.xiaoce.zhiguang.auth.domain.dto.*;
import com.xiaoce.zhiguang.auth.domain.vo.AuthResponse;
import com.xiaoce.zhiguang.auth.domain.vo.AuthUserResponse;
import com.xiaoce.zhiguang.auth.domain.vo.SendCodeResponse;
import com.xiaoce.zhiguang.auth.domain.vo.TokenResponse;
import com.xiaoce.zhiguang.auth.service.IAuthService;
import com.xiaoce.zhiguang.auth.service.impl.JwtServiceImpl;
import com.xiaoce.zhiguang.common.utils.GetClientInfoUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * @author 小策
 * @date 2020/12/30 15:47
 * @description: 这里主要处理用户的认证管理(登录、登出、注册等)
 */
@Tag(name = "认证模块")
@RestController
@RequestMapping("/api/v1/auth") // 接口版本化管理
@RequiredArgsConstructor // 自动生成构造函数进行 AuthService 注入
@Validated // 开启数据校验
public class AuthController {
    private final IAuthService authService; // final的作用：确保 AuthService 实例在构造函数中被初始化，后续不可变更
    private final JwtServiceImpl jwtService;

/**
 * 发送验证码接口
 * 该接口用于处理发送验证码的请求，接收前端传入的请求参数并进行处理
 *
 * @param request 发送验证码的请求对象，包含必要的验证码发送信息
 * @return SendCodeResponse 返回发送验证码的响应结果
 */
    @Operation(summary = "发送验证码")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200", description = "发送验证码成功",
                    content = @Content(schema = @Schema(implementation = SendCodeResponse.class))
            ),
            @ApiResponse(responseCode = "400", description = "发送验证码失败")
    })
    @PostMapping("/send-code")
    public SendCodeResponse sendCode(@Valid @RequestBody SendCodeRequest request) {
    // 调用认证服务处理发送验证码的逻辑
        return authService.sendCode(request);
    }
 // 调用authService的sendCode方法处理请求并返回响应结果
/**
 * 处理用户注册请求的接口方法
 * @param request 包含注册信息的请求体，使用@Valid进行参数校验
 * @return AuthResponse 包含认证信息的响应对象
 */
    @Operation(summary = "用户注册")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "注册成功",
                    content = @Content(schema = @Schema(implementation = AuthResponse.class))),
            @ApiResponse(responseCode = "400", description = "注册失败")
    })
    @PostMapping("/register")
    public AuthResponse register(@Valid @RequestBody RegisterRequest request ,  HttpServletRequest httpRequest) {
    // 调用认证服务处理用户注册逻辑，并返回认证响应
        return authService.register(request, GetClientInfoUtils.resolveClientInfo(httpRequest));
    }

/**
 * 处理用户登录请求的接口方法
 * @param request 登录请求体，包含用户名和密码等信息，使用@Valid注解进行参数校验
 * @param httpRequest 你的 LoginRequest 里只有账号密码，
 *                    但是你的 日志 (LoginLog) 需要记录用户的 IP 地址 和 浏览器设备 (User-Agent)。
 *                    这些信息不在 JSON Body 里，而在 HTTP Header 里。
 *                    所以我们需要这个原始对象来获取这些“环境信息”。
 * @return AuthResponse 返回认证结果，包含token等信息
 */
    @Operation(summary = "用户登录")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "登录成功",
                    content = @Content(schema = @Schema(implementation = AuthResponse.class))),
            @ApiResponse(responseCode = "400", description = "登录失败")}
    )
    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request , HttpServletRequest httpRequest) {
        return authService.login(request , GetClientInfoUtils.resolveClientInfo(httpRequest));
    }

/**
 * 刷新访问令牌的端点方法
 *
 * @param request 包含刷新令牌的请求体，使用@Valid注解进行验证
 * @return 返回一个新的TokenResponse对象，包含刷新后的访问令牌和相关信息
 */
    @Operation(summary = "刷新访问令牌")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "刷新令牌成功",
                    content = @Content(schema = @Schema(implementation = TokenResponse.class))),
            @ApiResponse(responseCode = "400", description = "刷新令牌失败")}
    )
    @PostMapping("/token/refresh")
    public TokenResponse refreshToken(@Valid @RequestBody TokenRefreshRequest request) {
    // 调用authService的refreshToken方法处理令牌刷新请求
        return authService.refreshToken(request);
    }

/**
 * 处理用户登出请求的控制器方法
 * @param request 包含刷新令牌的登出请求对象，使用@Valid注解确保请求体验证
 * @return 返回一个无内容的HTTP响应状态204 (NO_CONTENT)
 */
    @Operation(summary = "用户登出")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "登出成功"),
            @ApiResponse(responseCode = "400", description = "登出失败")}
    )
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@Valid @RequestBody LogoutRequest request) {
    // 调用认证服务处理登出逻辑，传入刷新令牌
        authService.logout(request.refreshToken());
    // 返回无内容响应，表示登出成功
        return ResponseEntity.noContent().build();
    }

/**
 * 获取当前认证用户信息的接口方法
 *
 * @param jwt 包含用户认证信息的JWT令牌对象，通过@AuthenticationPrincipal注解自动注入
 * @return AuthUserResponse 返回当前认证用户的详细信息
 * AuthenticationPrincipal 它直接从 Spring Security 的上下文中，把已经解析好的 Jwt 对象 抽出来交给你的方法使用。
 */
    @Operation(summary = "获取当前认证用户信息")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "获取用户信息成功",
                    content = @Content(schema = @Schema(implementation = AuthUserResponse.class))),
            @ApiResponse(responseCode = "400", description = "获取用户信息失败")}
    )
    @GetMapping("/me")
    public AuthUserResponse me(@AuthenticationPrincipal Jwt jwt){
    // 从JWT令牌中提取用户ID
        Long userId = jwtService.extractUserId(jwt);
    // 调用认证服务获取用户详细信息并返回
        return authService.me(userId);
    }

    /**
     * 使用验证码重置密码。
     * <p>
     * 验证标识与验证码后更新用户密码哈希，并撤销该用户所有刷新令牌以强制下线。
     *
     * @param request 请求体，包含：标识类型与值、验证码、新密码。
     * @return 空响应，HTTP 204 No Content。
     */
    @PostMapping("/password/reset")
    @Operation(summary = "使用验证码重置密码")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "重置密码成功"),
            @ApiResponse(responseCode = "400", description = "重置密码失败")}
    )
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody PasswordResetRequest request) {
        authService.resetPassword(request);
        return ResponseEntity.noContent().build();
    }


}
