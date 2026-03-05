package com.xiaoce.zhiguang.oss.controller;

import com.xiaoce.zhiguang.oss.domain.dto.StoragePresignRequest;
import com.xiaoce.zhiguang.oss.domain.vo.StoragePresignResponse;
import com.xiaoce.zhiguang.oss.service.IOssStorageService;
import com.xiaoce.zhiguang.auth.service.impl.JwtServiceImpl;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * OssStorageController
 * <p>
 * 对象存储的controller
 *
 * @author 小策
 * @date 2026/1/20 13:50
 */
@RequestMapping("/api/v1/storage")
@RestController
@Validated
@RequiredArgsConstructor
@Tag(name = "对象存储模块")
public class OssStorageController {
    private final IOssStorageService ossStorageService;
    private final JwtServiceImpl jwtService;

    /**
     * 获取用于直传的 PUT 预签名 URL。
     */
    @PostMapping("/presign")
    @Operation(
            summary = "获取OSS直传预签名URL", // 2. 简短的标题
            description = "前端在上传大文件（如文章图片、Markdown内容）之前，必须先调用此接口。" +
                    "接口会校验用户权限，并返回一个阿里云OSS的临时上传链接（PUT方法）。" +
                    "前端拿到链接后，请直接使用 HTTP PUT 方法将文件二进制流上传到该地址。" // 3. 详细的说明书
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200", description = "获取预签名URL成功",
                    content = @Content(schema = @Schema(implementation = StoragePresignResponse.class))
            ),
            @ApiResponse(responseCode = "400", description = "获取预签名URL失败")
    })
    public StoragePresignResponse presign(@Valid @RequestBody StoragePresignRequest request,
                                          @AuthenticationPrincipal Jwt jwt) {
        // 1. 既然是直传，必须知道是谁传的
        long userId = jwtService.extractUserId(jwt);

        // 2. 直接调用 Service 的高层业务方法
        return ossStorageService.createPresign(request, userId);
    }



}
