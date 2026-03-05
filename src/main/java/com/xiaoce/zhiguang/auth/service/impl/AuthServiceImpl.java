package com.xiaoce.zhiguang.auth.service.impl;

import com.xiaoce.zhiguang.auth.authConfig.AuthProperties;
import com.xiaoce.zhiguang.auth.domain.dto.*;
import com.xiaoce.zhiguang.auth.domain.vo.AuthResponse;
import com.xiaoce.zhiguang.auth.domain.vo.AuthUserResponse;
import com.xiaoce.zhiguang.auth.domain.vo.SendCodeResponse;
import com.xiaoce.zhiguang.auth.domain.vo.TokenResponse;
import com.xiaoce.zhiguang.auth.service.IAuthService;
import com.xiaoce.zhiguang.auth.service.ILoginLogsService;
import com.xiaoce.zhiguang.auth.service.IRefreshTokenStore;
import com.xiaoce.zhiguang.common.enums.ChannelType;
import com.xiaoce.zhiguang.common.enums.IdentifierType;
import com.xiaoce.zhiguang.common.enums.VerificationCodeStatus;
import com.xiaoce.zhiguang.common.enums.VerificationScene;
import com.xiaoce.zhiguang.common.exception.BusinessException;
import com.xiaoce.zhiguang.common.exception.ErrorCode;
import com.xiaoce.zhiguang.common.utils.IdentifierValidatorUtils;
import com.xiaoce.zhiguang.user.domain.po.Users;
import com.xiaoce.zhiguang.user.service.IUserService;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;



/**
 * <p>
 *
 * @author 小策
 * @date 2026/1/15
 * @description
 */
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements IAuthService {

    private final VerificationImpl verification;
    private final IUserService userService;
    private final AuthProperties properties;
    private final JwtServiceImpl jwtService;
    private final IRefreshTokenStore refreshTokenStore;
    private final ILoginLogsService loginLogsService;
    private final PasswordEncoder passwordEncoder;


    /**
     * 标准化标识文本：手机号去空格、邮箱转小写并去空格。
     * Locale.ROOT 强制指定使用**“英语/计算机通用的标准”**来进行大小写转换，与服务器当前的语言环境解耦。
     * @param type       标识类型：PHONE 或 EMAIL。
     * @param identifier 原始标识文本。
     * @return 标准化后的标识文本。
     */
    private String normalizeIdentifier(IdentifierType type, String identifier) {
        return switch (type) {
            // 情况 1：如果是手机号 (PHONE)
            // 动作：只去除首尾空格
            // 例子：" 1380066 " -> "1380066"
            case PHONE -> identifier.trim();

            // 情况 2：如果是邮箱 (EMAIL)
            // 动作：去除首尾空格 + 转为全小写
            // 例子：" User@Example.Com " -> "user@example.com"
            // 细节：Locale.ROOT 是为了防止国际化大小写转换出 Bug
            case EMAIL -> identifier.trim().toLowerCase(Locale.ROOT);
        };
    }
/**
 * 检查指定类型的标识符是否已存在
 *
 * @param type 账号类型，不能为空，包括PHONE和EMAIL两种类型
 * @param normalized 标准化后的账号字符串
 * @return 如果标识符已存在返回true，否则返回false
 */
    private boolean identifierIsExist(@NotNull(message = "账号类型不能为空") IdentifierType type,
                                      String normalized) {
    // 使用switch表达式根据不同的账号类型调用对应的查询方法
        return switch (type){
        // 当类型为PHONE时，检查手机号是否已存在
            case PHONE -> userService.existsByPhone(normalized);
        // 当类型为EMAIL时，检查邮箱是否已存在
            case EMAIL -> userService.existsByEmail(normalized);
        };
    }
    /**
     * 验证手机号或邮箱格式的私有方法
     * @param type 账号类型枚举，包括手机号和邮箱
     * @param identifier 需要验证的手机号或邮箱字符串
     * @throws BusinessException 当格式不正确或账号类型不支持时抛出业务异常
     */
    private void validPhoneOrEmail(IdentifierType type, String identifier) {
        // 使用switch表达式根据账号类型进行验证
        switch (type) {
            // 当类型为手机号时
            case PHONE -> {
                // 调用验证工具类验证手机号格式，如果不合法则抛出业务异常
                if(!IdentifierValidatorUtils.isValidPhone(identifier)){
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "手机号格式不正确");
                }
            }
            // 当类型为邮箱时
            case EMAIL -> {
                // 调用验证工具类验证邮箱格式，如果不合法则抛出业务异常
                if(!IdentifierValidatorUtils.isValidEmail(identifier)) {
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "邮箱格式不正确");
                }
            }
            // 当类型为其他不支持类型时
            default -> throw new BusinessException(ErrorCode.BAD_REQUEST,"账号类型不正确");
        }
    }

/**
 * 确保证据码验证成功的方法
 * @param result 验证结果对象，包含验证状态和相关信息
 * @throws BusinessException 当验证失败时抛出业务异常，包含对应的错误码和提示信息
 */
    private void ensureVerificationSuccess(VerificationCheckResult result) {
    // 如果验证通过，直接返回
        if (result.isValid()) return;
        // 2. 利用 Switch 表达式匹配错误类型
        VerificationCodeStatus status = result.status();
        ErrorCode errorCode = switch (status) {
            // 支持合并写法 - 当验证码已过期时
            case EXPIRED -> ErrorCode.VERIFICATION_NOT_FOUND;
        // 当验证码无效时
            case INVALID-> ErrorCode.VERIFICATION_MISMATCH;
        // 当验证码请求过于频繁时
            case TOO_FREQUENT -> ErrorCode.VERIFICATION_TOO_MANY_ATTEMPTS;
            // 兜底逻辑 - 处理其他未知错误情况
            default -> ErrorCode.BAD_REQUEST;
        };
    // 抛出业务异常，包含对应的错误码和提示信息
        throw new BusinessException(errorCode, "验证码校验错误!");
    }

/**
 * 生成默认的用户昵称
 * 该方法会生成一个以"知光用户"为前缀，加上UUID随机字符串后8位的组合作为昵称
 * @return 返回生成的默认昵称字符串
 */
    private String generateDefaultNickname() {
    // 使用UUID生成随机字符串，并截取前8位作为昵称的后缀
        return "知光用户" + UUID.randomUUID().toString().substring(0, 8);
    }

/**
 * 验证密码格式的有效性
 * @param password 需要验证的密码字符串
 * @throws BusinessException 当密码不符合要求时抛出业务异常
 */
    private void validPassword(String password) {
    // 检查密码是否为空或空白字符串
        if (!StringUtils.hasText(password)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "密码不能为空");
        }
    // 去除密码首尾空白字符
        String trimmed = password.trim();
    // 检查密码长度是否小于最小长度要求
        if (trimmed.length() < properties.getPassword().getMinLength()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "密码长度不能小于" + properties.getPassword().getMinLength());
        }
    // 检查密码是否包含字母
        boolean hasLetter = trimmed.chars().anyMatch(Character::isLetter);
    // 检查密码是否包含数字
        boolean hasDigit = trimmed.chars().anyMatch(Character::isDigit);
    // 确保密码同时包含字母和数字
        if (!hasLetter || !hasDigit) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "密码必须包含字母和数字");
        }
    }

/**
 * 存储刷新令牌的方法
 * @param tokenPair 包含访问令牌和刷新令牌的对象
 * @param userId 用户ID
 */
    private void storeRefreshToken(TokenPair tokenPair, Long userId) {
    // 计算当前时间到刷新令牌过期时间的持续时间
        Duration ttl = Duration.between(Instant.now(),tokenPair.refreshTokenExpiresAt());
    // 如果持续时间是负数（即已过期），则设置为0
        if (ttl.isNegative()){
            ttl = Duration.ZERO;
        }
    // 将刷新令牌与用户ID一起存储，并设置生存时间(TTL)
        refreshTokenStore.saveRefreshToken(userId, tokenPair.refreshTokenId(), ttl);
    }
/**
 * 将TokenPair对象映射为TokenResponse对象
 * @param tokenPair 包含访问令牌和刷新令牌信息的对象
 * @return TokenResponse 包含令牌信息的响应对象
 */
    private TokenResponse mapToToken(TokenPair tokenPair) {
    // 创建一个新的TokenResponse对象，使用TokenPair中的相关信息
        return new TokenResponse(
                tokenPair.accessToken(),                    // 访问令牌
                tokenPair.accessTokenExpiresAt(),          // 访问令牌过期时间
                tokenPair.refreshToken(),                  // 刷新令牌
                tokenPair.refreshTokenExpiresAt()          // 刷新令牌过期时间
        );
    }

/**
 * 将用户实体对象映射为认证用户响应对象
 * @param user 用户实体对象
 * @return 返回映射后的认证用户响应对象
 */
    private AuthUserResponse mapToUser(Users user) {
       // 创建并返回一个新的AuthUserResponse对象，使用用户实体中的相应属性进行初始化,这里没有返回密码，也是为了安全问题
       return new AuthUserResponse(
                // 用户ID
                user.getId(),
                // 用户昵称
                user.getNickname(),
                // 用户头像
                user.getAvatar(),
                // 用户手机号
                user.getPhone(),
                // 用户zgId
                user.getZgId(),
                // 用户生日
                user.getBirthday(),
                // 用户学校
                user.getSchool(),
                // 用户个人简介
                user.getBio(),
                // 用户性别
                user.getGender(),
                // 用户标签的JSON格式
                user.getTagsJson()
        );
    }

/**
 * 根据手机号或邮箱查找用户
 * @param type 标识类型，可以是PHONE或EMAIL
 * @param normalized 标准化的手机号或邮箱字符串
 * @return 返回一个包含用户的Optional对象，如果未找到则返回Optional.empty()
 */
    private Optional<Users> findUserByPhoneOrEmail(IdentifierType type, String normalized) {
        return switch (type) {
            case PHONE -> userService.findByPhone(normalized);
            case EMAIL -> userService.findByEmail(normalized);
            default -> Optional.empty();
        };
    }
    private Jwt decodeRefreshToken(String refreshToken) {
        try {
            return  jwtService.decode(refreshToken);
        }catch (Exception e){
            throw new BusinessException(ErrorCode.BAD_REQUEST,"刷新令牌无效");
        }
    }

    /**
     * 安全解码刷新令牌，失败时抛业务异常。
     *
     * @param refreshToken 刷新令牌字符串。
     * @return 解析得到的 JWT。
     * @throws BusinessException 当刷新令牌无法解析时抛出。
     */
    private Optional<Jwt> decodeRefreshTokenSafely(String refreshToken) {
        try {
            return Optional.of(jwtService.decode(refreshToken));
        } catch (JwtException e) {
          return Optional.empty();
        }
    }
    /**
 * 发送验证码的方法实现
 * @param request 发送验证码的请求对象，包含场景、标识符类型和标识符等信息
 * @return SendCodeResponse 包含发送结果的响应对象，包含标识符、场景和过期时间等信息
 */
    @Override
    public SendCodeResponse sendCode(SendCodeRequest request) {
    // 获取请求中的验证场景和标识符类型
        VerificationScene scene = request.scene();
        IdentifierType type = request.identifierType();
    // 对标识符进行规范化处理
        String normalized = normalizeIdentifier(type, request.identifier());
    // 检查标识符是否存在
        boolean exist = identifierIsExist(request.identifierType(), normalized);
    // 如果是注册场景且标识符已存在，抛出业务异常
        if (scene == VerificationScene.REGISTER && exist) {
            throw new BusinessException(ErrorCode.IDENTIFIER_EXISTS,"当前注册的账号已经存在");
        }
    // 如果是登录或重置密码场景且标识符不存在，抛出业务异常
        if ((scene == VerificationScene.LOGIN || scene == VerificationScene.RESET_PASSWORD) && !exist) {
            throw new BusinessException(ErrorCode.IDENTIFIER_NOT_FOUND,"当前账号不存在");
        }
    // 调用验证服务发送验证码
        SendCodeResult result = verification.sendCode(scene, request.identifier());
    // 返回包含验证码发送结果的响应对象
       return new SendCodeResponse(result.identifier(),result.scene(),result.expireSeconds());
    }

/**
 * 用户注册方法
 * @param request 注册请求参数，包含用户标识信息、密码、验证码等
 * @param clientInfo 客户端信息，包含IP地址和User-Agent等
 * @return AuthResponse 包含用户信息和访问令牌的响应对象
 */
    @Override
    public AuthResponse register(RegisterRequest request, ClientInfo clientInfo) {
    // 检查用户是否同意服务条款
           if (!request.agreeTerms()) {
               throw new BusinessException(ErrorCode.TERMS_NOT_ACCEPTED, "请同意用户协议");
           }
    // 获取用户标识类型和标识值
        IdentifierType type = request.identifierType();
        String identifier = request.identifier();
    // 验证手机号或邮箱格式是否正确
        validPhoneOrEmail(type, identifier);
    // 规范化用户标识（如去除空格、统一格式等）
        String normalize = normalizeIdentifier(request.identifierType(), identifier);
    // 检查标识是否已存在
        boolean exist = identifierIsExist(type, normalize);
        if (exist) {
            throw new BusinessException(ErrorCode.IDENTIFIER_EXISTS, "当前注册的账号已经存在");
        }
    // 验证注册场景下的验证码
        VerificationCheckResult result = verification.verify(VerificationScene.REGISTER, normalize, request.code());
        ensureVerificationSuccess(result);
        //创建用户对象
        Users user = Users.builder()
                    .phone(type == IdentifierType.PHONE ? normalize : null)  // 如果是手机号则设置，否则为null
                    .email(type == IdentifierType.EMAIL ? normalize : null)   // 如果是邮箱则设置，否则为null
                    .nickname(generateDefaultNickname())  // 生成默认昵称
                    .avatar("https://xiaoce-zhiguang.oss-cn-shenzhen.aliyuncs.com/default.jpg")  // 设置默认头像
                    .bio("这个人很懒，什么都没有留下")  // 设置默认个人简介
                    .tagsJson("[]")  // 设置默认标签列表
                    .build();
    // 如果用户提供了密码，则验证并设置密码哈希值
        if (StringUtils.hasText(request.password())) {
            validPassword(request.password());
            user.setPasswordHash(passwordEncoder.encode(request.password()));
        }
        //如果你用的是 MP 默认的雪花算法 (Snowflake)，ID 甚至在插入数据库之前就已经在 Java 层生成并填好了。
        userService.insert(user);
        //生成令牌对
        TokenPair tokenPair = jwtService.issueTokenPair(user);
        //将刷新令牌存储到 Redis
        storeRefreshToken(tokenPair, user.getId());
        //记录登录日志
        loginLogsService.saveLoginLogs(user.getId(),request.identifier(),
                clientInfo.ip(),clientInfo.userAgent(), ChannelType.REGISTER.getCode(), "SUCCESS");
        //返回数据，这里使用mapTo等方法也是为了安全考虑，不把数据库中的一些隐私数据返回给前端
        return new AuthResponse(mapToToken(tokenPair),mapToUser(user));
    }
    @Override
    public AuthResponse login(LoginRequest request, ClientInfo httpRequest) {
        // 1. 校验账号格式（手机号或邮箱）
        validPhoneOrEmail(request.identifierType(), request.identifier());
        // 2. 标准化账号标识（手机号去空格、邮箱转小写）
        String normalized = normalizeIdentifier(request.identifierType(), request.identifier());
        // 3. 根据账号类型和标准化后的标识查找用户
        Optional<Users> userOptional = findUserByPhoneOrEmail(request.identifierType(),normalized);
        // 4. 如果用户不存在，抛出异常
        if (userOptional.isEmpty()) {
            throw new BusinessException(ErrorCode.IDENTIFIER_NOT_FOUND,"当前账号不存在");
        }
        // 5. 获取用户对象
        Users user = userOptional.get();
        // 6. 如果提供了密码，则进行密码验证
        if (StringUtils.hasText(request.password())) {
            // 6.1 校验密码格式
            validPassword(request.password());
            // 6.2 验证密码是否匹配
            if(!StringUtils.hasText(user.getPasswordHash()) || !passwordEncoder.matches(request.password(),user.getPasswordHash())) {
                // 6.3 密码验证失败，记录登录失败日志
                loginLogsService.saveLoginLogs(user.getId(), request.identifier(),
                        httpRequest.ip(), httpRequest.userAgent(), ChannelType.FORGET_PASSWORD.getCode(), "FAILED");
                // 6.4 抛出密码错误异常
                throw new BusinessException(ErrorCode.INVALID_CREDENTIALS,"密码错误");
            }
        // 7. 如果提供了验证码，则进行验证码验证
        }else if (StringUtils.hasText(request.code())) {
            try {
                // 7.1 验证验证码是否正确
                ensureVerificationSuccess(verification.verify(VerificationScene.LOGIN, normalized, request.code()));
            }catch (BusinessException e) {
                // 7.2 验证码验证失败，记录登录失败日志
                loginLogsService.saveLoginLogs(user.getId(), request.identifier(),
                        httpRequest.ip(), httpRequest.userAgent(), ChannelType.LOGIN_CODE.getCode(), "FAILED");
                // 7.3 抛出验证码错误异常
                throw new BusinessException(ErrorCode.VERIFICATION_MISMATCH,"验证码错误");
            }
        }
        // 8. 如果既没有提供密码也没有提供验证码，抛出异常
        else {
            throw new BusinessException(ErrorCode.BAD_REQUEST,"请提供密码或验证码");
        }
        // 9. 验证通过后，生成访问令牌和刷新令牌
        TokenPair tokenPair = jwtService.issueTokenPair(user);
        // 10. 存储刷新令牌
        storeRefreshToken(tokenPair, user.getId());
        // 11. 记录登录成功日志
        loginLogsService.saveLoginLogs(user.getId(), request.identifier(), httpRequest.ip(),
                httpRequest.userAgent(), ChannelType.LOGIN_SUCCESS.getCode(), "SUCCESS");
        // 12. 返回认证响应，包含令牌和用户信息
        return new AuthResponse(mapToToken(tokenPair),mapToUser(user));
}

    /**
     * 退出登录
     * @param refreshToken 刷新令牌
     */
 @Override
public void logout(String refreshToken) {
    // 安全地解码刷新令牌，如果解码成功则执行后续操作
    decodeRefreshTokenSafely(refreshToken).ifPresent(jwt -> {
        // 检查令牌类型是否为"refresh"类型
        if (Objects.equals("refresh", jwtService.extractTokenType(jwt))) {
            // 从JWT中提取用户ID
            Long userId = jwtService.extractUserId(jwt);
            // 从JWT中提取令牌ID
            String tokenId = jwtService.extractTokenId(jwt);
            // 从刷新令牌存储中移除对应的令牌，实现注销功能
            refreshTokenStore.removeRefreshToken(userId, tokenId);
        }
    });
}

    /**
     * 刷新访问令牌的方法
     * 该方法接收一个TokenRefreshRequest对象作为参数，用于刷新用户的访问令牌
     *
     * @param request 包含刷新令牌所需信息的请求对象
     * @return TokenResponse 返回新的令牌响应对象，当前实现返回null
     */
    @Override
    /**
     * 使用刷新令牌获取新的访问令牌和刷新令牌对
     * @param request 包含刷新令TokenRefreshRequest的请求对象
     * @return TokenResponse 包含新的访问令牌和刷新令牌的响应对象
     */
    public TokenResponse refreshToken(TokenRefreshRequest request) {
        // 从请求中获取刷新令牌
        String refreshToken = request.refreshToken();
        // 1. 安全地解码刷新令牌，如果解码成功则执行后续操作
        Jwt  jwt  = decodeRefreshToken(refreshToken);

        // 检查JWT是否为空或不是刷新令牌类型
        if(jwt == null || !Objects.equals("refresh", jwtService.extractTokenType(jwt))) {
            throw new BusinessException(ErrorCode.REFRESH_TOKEN_INVALID, "无效的刷新令牌");
        }
        // 2. 从JWT中提取用户ID
        Long userId = jwtService.extractUserId(jwt);
        // 3. 从JWT中提取令牌ID
        String tokenId = jwtService.extractTokenId(jwt);
        // 4. 从刷新令牌存储中获取令牌信息，如果验证失败则抛出异常
        if (!refreshTokenStore.verifyRefreshToken(userId, tokenId)){
            throw new BusinessException(ErrorCode.REFRESH_TOKEN_INVALID, "无效的刷新令牌");
        }
        // 根据用户ID查找用户，如果用户不存在则抛出异常
        Users user = userService.findById(userId).orElseThrow(
                () -> new BusinessException(ErrorCode.IDENTIFIER_NOT_FOUND, "用户不存在"));
        // 5. 生成新的刷新令牌对
        TokenPair tokenPair = jwtService.issueTokenPair(user);
        //删除刷新令牌
        refreshTokenStore.removeRefreshToken(user.getId(), tokenId);
        // 6. 存储新的刷新令牌
        storeRefreshToken(tokenPair, userId);
        // 将令牌对映射为响应对象并返回
        return mapToToken(tokenPair);
    }



    /**
     * 根据用户ID获取当前用户信息
     * @param userId 用户ID
     * @return AuthUserResponse 包含用户信息的响应对象
     * @throws BusinessException 当用户不存在时抛出异常
     */
    @Override
    public AuthUserResponse me(Long userId) { // 实现me方法，用于获取当前用户信息
        // 通过用户ID查找用户，如果不存在则抛出业务异常
        Users user = userService.findById(userId).orElseThrow(
                () -> new BusinessException(ErrorCode.IDENTIFIER_NOT_FOUND, "用户不存在"));
        // 将用户实体对象转换为响应对象并返回
        return mapToUser(user);
    }

/**
 * 重置用户密码的方法
 * @param request 密码重置请求对象，包含标识符类型、标识符、新密码和验证码等信息
 */
    @Override
    public void resetPassword(PasswordResetRequest request) {
    // 验证手机号或邮箱格式是否正确
        validPhoneOrEmail(request.identifierType(), request.identifier());
    // 获取新密码并验证密码格式是否符合要求
        String newPassword = request.newPassword();
        validPassword(newPassword);
    // 标准化处理标识符（如去除空格、统一大小写等）
        String normalized = normalizeIdentifier(request.identifierType(), request.identifier());
    // 根据标识符查找用户，如果用户不存在则抛出业务异常
        Users user = findUserByPhoneOrEmail(request.identifierType(), normalized).orElseThrow(() -> new BusinessException(ErrorCode.IDENTIFIER_NOT_FOUND, "用户不存在"));
    // 验证重置密码场景下的验证码是否正确
        VerificationCheckResult result = verification.verify(VerificationScene.RESET_PASSWORD, normalized, request.code());
        ensureVerificationSuccess(result);
    // 更新用户密码，并清除所有刷新令牌
        userService.updatePassword(user.getId(), newPassword);
        refreshTokenStore.removeAllRefreshToken(user.getId());
    }
}
