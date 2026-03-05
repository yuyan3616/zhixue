package com.xiaoce.zhiguang.relation.controller;

import com.xiaoce.zhiguang.auth.service.impl.JwtServiceImpl;
import com.xiaoce.zhiguang.relation.service.IRelationService;
import com.xiaoce.zhiguang.user.domain.vo.ProfileResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * RelationController
 * <p>
 *
 * 关系接口控制器
 * 职责：关注/取消关注、关系三态查询、关注/粉丝列表（偏移与游标）、用户维度计数读取与采样自检。
 * 缓存：ZSet 存储关注/粉丝列表；用户计数采用 SDS 固定结构（5×4 字节，大端编码），提供采样一致性校验与按需重建。
 *
 *
 * @author 小策
 * @date 2026/2/4 19:47
 */
@RestController
@RequestMapping("/api/v1/relation")
@RequiredArgsConstructor
@Validated
@Tag(name = "用户关系模块")
public class RelationController {

    private final IRelationService relationService;
    private final JwtServiceImpl jwtService;

/**
 * 处理用户关注请求的接口方法
 * @param toUserId 被关注用户的ID
 * @param jwt 包含当前用户认证信息的JWT令牌
 * @return 关注操作是否成功
 */
    @PostMapping("/follow")
    @Operation(summary = "关注用户", description = "关注指定用户",
            responses = {
            @ApiResponse(responseCode = "200", description = "关注成功"),
            @ApiResponse(responseCode = "401", description = "用户未登录或 Token 过期"),
            @ApiResponse(responseCode = "400", description = "请求参数错误")
            })
    public boolean follow(@RequestParam("toUserId") long toUserId, @AuthenticationPrincipal Jwt jwt) {
        long uid = jwtService.extractUserId(jwt);  // 从JWT令牌中提取当前用户的ID
        return relationService.follow(uid, toUserId);  // 调用关注服务执行关注操作
    }

/**
 * 取消关注用户的接口方法
 * 该方法处理HTTP POST请求，用于取消当前用户对指定用户的关注关系
 *
 * @param toUserId 要被取消关注的用户ID
 * @param jwt 包含当前用户认证信息的JWT令牌
 * @return 操作结果，true表示取消关注成功，false表示失败
 */
    @PostMapping("/unfollow")
    @Operation(summary = "取消关注用户", description = "取消关注指定用户",
    responses = {
            @ApiResponse(responseCode = "200", description = "取消关注成功"),
            @ApiResponse(responseCode = "401", description = "用户未登录或 Token 过期"),
            @ApiResponse(responseCode = "400", description = "请求参数错误")})
    public boolean unfollow(@RequestParam("toUserId") long toUserId, @AuthenticationPrincipal Jwt jwt) {
    // 从JWT令牌中提取当前用户的ID
        long uid = jwtService.extractUserId(jwt);
    // 调用关系服务层的方法执行取消关注操作
        return relationService.unfollow(uid, toUserId);
    }

/**
 * 获取当前用户与指定用户之间的关系状态
 *
 * @param toUserId 目标用户的ID
 * @param jwt 包含当前用户信息的JWT认证主体
 * @return 包含关系状态的Map，键为目标用户ID，值为是否关注/被关注等关系状态
 */

    @GetMapping("/status")
    @Operation(summary = "获取用户关系状态", description = "获取当前用户与指定用户之间的关系状态",
            responses = {
            @ApiResponse(responseCode = "200", description = "获取关系状态成功"),
            @ApiResponse(responseCode = "401", description = "用户未登录或 Token 过期"),
            @ApiResponse(responseCode = "400", description = "请求参数错误")
            })
    public Map<String, Boolean> status(@RequestParam("toUserId") long toUserId, @AuthenticationPrincipal Jwt jwt) {
        long uid = jwtService.extractUserId(jwt);
        return relationService.relationStatus(uid, toUserId);
    }
/**
 * 获取用户关注列表的接口方法
 * 通过GET请求访问，需要提供用户ID参数，并支持分页查询
 *
 * @param userId 用户ID，必填参数，用于指定要查询的用户
 * @param limit 每页返回的关注用户数量，默认值为20，最小值为1，最大值为100
 * @param offset 分页偏移量，默认值为0，用于指定从第几个记录开始返回
 * @param cursor 分页游标，可选参数，用于实现基于游标的分页
 * @return 返回ProfileResponse类型的用户关注列表
 */
    @GetMapping("/following")
    @Operation(summary = "获取关注列表", description = "获取当前用户关注的用户列表",
            responses = {
            @ApiResponse(responseCode = "200", description = "获取关注列表成功"),
            @ApiResponse(responseCode = "401", description = "用户未登录或 Token 过期"),
            @ApiResponse(responseCode = "400", description = "请求参数错误")
            })
    public List<ProfileResponse> following(@RequestParam("userId") long userId,
                                           @RequestParam(value = "limit", defaultValue = "20") int limit,
                                           @RequestParam(value = "offset", defaultValue = "0") int offset,
                                           @RequestParam(value = "cursor", required = false) Long cursor){
    // 对limit参数进行校验，确保其在1-100的范围内
        int need = Math.min(Math.max(1, limit), 100);
    // 调用relationService的followingProfiles方法获取关注列表
        return relationService.followingProfiles(userId, need, Math.max(offset, 0), cursor);
    }

/**
 * 获取粉丝列表的接口方法
 * 使用 GET 方式访问，需要传入用户ID及相关参数
 *
 * @param userId 用户ID，必填参数
 * @param limit 返回记录数量，默认20，最大100，最小1
 * @param offset 偏移量，默认0，不能为负数
 * @param cursor 分页游标，可选参数，用于分页查询
 * @return 返回粉丝列表，类型为ProfileResponse的List集合
 */
    @GetMapping("/followers")
    @Operation(summary = "获取粉丝列表", description = "获取当前用户的粉丝列表",
            responses = {
            @ApiResponse(responseCode = "200", description = "获取粉丝列表成功"),
            @ApiResponse(responseCode = "401", description = "用户未登录或 Token 过期"),
            @ApiResponse(responseCode = "400", description = "请求参数错误")
            })
    public List<ProfileResponse> followers(@RequestParam("userId") long userId,
                                           @RequestParam(value = "limit", defaultValue = "20") int limit,
                                           @RequestParam(value = "offset", defaultValue = "0") int offset,
                                           @RequestParam(value = "cursor", required = false) Long cursor) {
    // 对limit参数进行校验，确保在1-100之间
        int need = Math.min(Math.max(limit, 1), 100);
    // 调用服务层方法获取粉丝列表，确保offset不小于0
        return relationService.followersProfiles(userId, need, Math.max(offset, 0), cursor);
    }
/**
 * 获取指定用户的计数信息接口
 * @param userId 用户ID，作为查询参数
 * @return 返回包含计数信息的Map，键为String类型，值为Long类型
 */
    @GetMapping("/counter")
    @Operation(summary = "获取用户计数信息", description = "获取指定用户的计数信息",
            responses = {
            @ApiResponse(responseCode = "200", description = "获取计数信息成功"),
            @ApiResponse(responseCode = "401", description = "用户未登录或 Token 过期"),
            @ApiResponse(responseCode = "400", description = "请求参数错误")
            })
    public Map<String, Long> counter(@RequestParam("userId") long userId) {
    // 调用relationService的counter方法获取指定用户的计数信息
        return relationService.counter(userId);
    }

}
