package com.xiaoce.zhiguang.user.controller;

import com.xiaoce.zhiguang.oss.service.Impl.OssStorageServiceImpl;
import com.xiaoce.zhiguang.auth.service.impl.JwtServiceImpl;
import com.xiaoce.zhiguang.user.domain.dto.ProfilePatchRequest;
import com.xiaoce.zhiguang.user.domain.vo.ProfileResponse;
import com.xiaoce.zhiguang.user.service.IUserProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * ProfileController
 * <p>
 * 用户简介相关业务的controller
 *
 * @author 小策
 * @date 2026/1/20 16:44
 */
@RestController
@Tag(name = "用户资料模块")
@RequestMapping("/api/v1/profile")
@Validated
@RequiredArgsConstructor
public class ProfileController {

    private final IUserProfileService profileService;
    private final JwtServiceImpl jwtService;
    private final OssStorageServiceImpl ossStorageService;

    /**
     *  PATCH (局部修改)
     * 操作目标: 资源的部分字段
     * 提交要求: 只需提交想修改的字段
     * 幂等性: 通常不幂等（取决于具体实现）
     * 使用场景: 只需要发一个头像 URL 或文件即可
     */

    @PatchMapping
    @Operation(
            summary = "局部更新个人资料",
            description = "采用 PATCH 语义，仅提交需要修改的字段（如昵称、简介等）。未提交的字段在数据库中保持不变。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "更新成功",
                    content = @Content(schema = @Schema(implementation = ProfileResponse.class))),
            @ApiResponse(responseCode = "400", description = "参数校验失败或业务逻辑错误"),
            @ApiResponse(responseCode = "401", description = "未登录或 Token 无效")
    })
    public ProfileResponse patch(@AuthenticationPrincipal Jwt jwt,
                                 @Valid @RequestBody ProfilePatchRequest request) {
        long userId = jwtService.extractUserId(jwt);
        return profileService.updateProfile(userId, request);
    }

    @PostMapping(value = "/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "更新用户头像",
            description = "上传图片文件，后端会将其存入 OSS 并同步更新用户表中的头像地址。注意：请求头需设为 multipart/form-data。"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "更新成功",
                    content = @Content(schema = @Schema(implementation = ProfileResponse.class))),
            @ApiResponse(responseCode = "400", description = "文件读取失败或格式不正确")
    })
    public ProfileResponse updateAvatar(
            @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "头像文件流", required = true) @RequestPart("file") MultipartFile file
    ) {
        long userId = jwtService.extractUserId(jwt);
        // 1. 调用 OSS 基础模块上传文件并获取 URL
        String url = ossStorageService.updateAvatar(userId, file);
        // 2. 调用用户业务模块更新数据库
        return  profileService.updateAvatar(userId, url);
    }
}
