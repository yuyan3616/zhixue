package com.xiaoce.zhiguang.counter.controller;

import com.xiaoce.zhiguang.auth.service.impl.JwtServiceImpl;
import com.xiaoce.zhiguang.counter.domain.dto.ActionRequest;
import com.xiaoce.zhiguang.counter.service.impl.CounterService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * ActionController
 * <p>
 * 点赞/收藏行为controller
 *
 * @author 小策
 * @date 2026/1/27 12:54
 */
@RestController
@RequestMapping("/api/v1/action")
@Validated
@RequiredArgsConstructor
@Tag(name = "行为计数模块", description = "用于点赞/收藏等操作的控制器")
public class ActionController {
    private final CounterService counterService;
    private final JwtServiceImpl jwtService;

    @PostMapping("/like")
    @Operation(summary = "点赞",
            description = "对指定实体（如文章、评论）进行点赞操作。",
            responses ={
                    @ApiResponse(responseCode = "400", description = "请求参数校验失败（ID为空或类型错误）"),
                    @ApiResponse(responseCode = "401", description = "用户未登录或 Token 过期"),
                    @ApiResponse(responseCode = "200", description = "操作成功")
            })
    public ResponseEntity<Map<String, Object>> like(@Valid @RequestBody ActionRequest req,
                                                    @AuthenticationPrincipal Jwt jwt) {
        Long userId = jwtService.extractUserId(jwt);
        boolean change = counterService.like(req.entityType(), req.entityId(), userId);
        return ResponseEntity.ok(Map.of(
                "change", change,
                "count", counterService.isLiked(req.entityType(), req.entityId(), userId)
        ));
    }
    @PostMapping("/unlike")
    @Operation(summary = "取消点赞",
            description = "对指定实体（如文章、评论）进行取消点赞操作。",
            responses ={
                    @ApiResponse(responseCode = "400", description = "请求参数校验失败（ID为空或类型错误）"),
                    @ApiResponse(responseCode = "401", description = "用户未登录或 Token 过期"),
                    @ApiResponse(responseCode = "200", description = "操作成功")

            })
    public ResponseEntity<Map<String, Object>> unlike(@Valid @RequestBody ActionRequest req,
                                                      @AuthenticationPrincipal Jwt jwt) {
        long uid = jwtService.extractUserId(jwt);
        boolean changed = counterService.unlike(req.entityType(), req.entityId(), uid);
        return ResponseEntity.ok(Map.of(
                "changed", changed, // 状态是否发生变化
                "liked", counterService.isLiked(req.entityType(), req.entityId(), uid)
        ));
    }

    @PostMapping("/fav")
    @Operation(summary = "收藏",
            description = "对指定实体（如文章、评论）进行收藏操作。",
            responses ={
                    @ApiResponse(responseCode = "400", description = "请求参数校验失败（ID为空或类型错误）"),
                    @ApiResponse(responseCode = "401", description = "用户未登录或 Token 过期"),
                    @ApiResponse(responseCode = "200", description = "操作成功")
            })
    public ResponseEntity<Map<String, Object>> fav(@Valid @RequestBody ActionRequest req,
                                                   @AuthenticationPrincipal Jwt jwt) {
        long uid = jwtService.extractUserId(jwt);
        boolean changed = counterService.fav(req.entityType(), req.entityId(), uid);
        return ResponseEntity.ok(Map.of(
                "changed", changed, // 状态是否发生变化
                "faved", counterService.isFaved(req.entityId(), req.entityId(), uid)
        ));
    }

    @PostMapping("/unfav")
    @Operation(summary = "取消收藏",
            description = "对指定实体（如文章、评论）进行取消收藏操作。",
            responses ={
                    @ApiResponse(responseCode = "400", description = "请求参数校验失败（ID为空或类型错误）"),
                    @ApiResponse(responseCode = "401", description = "用户未登录或 Token 过期"),
                    @ApiResponse(responseCode = "200", description = "操作成功")
            })
    public ResponseEntity<Map<String, Object>> unfav(@Valid @RequestBody ActionRequest req,
                                                     @AuthenticationPrincipal Jwt jwt) {
        long uid = jwtService.extractUserId(jwt);
        boolean changed = counterService.unfav(req.entityType(), req.entityId(), uid);
        return ResponseEntity.ok(Map.of(
                "changed", changed, // 状态是否发生变化
                "faved", counterService.isFaved(req.entityType(), req.entityId(), uid)
        ));
    }



}
