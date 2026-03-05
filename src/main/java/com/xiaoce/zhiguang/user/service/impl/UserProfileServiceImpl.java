package com.xiaoce.zhiguang.user.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.xiaoce.zhiguang.common.exception.BusinessException;
import com.xiaoce.zhiguang.common.exception.ErrorCode;
import com.xiaoce.zhiguang.user.domain.dto.ProfilePatchRequest;
import com.xiaoce.zhiguang.user.domain.po.Users;
import com.xiaoce.zhiguang.user.domain.vo.ProfileResponse;
import com.xiaoce.zhiguang.user.mapper.UsersMapper;
import com.xiaoce.zhiguang.user.service.IUserProfileService;
import com.xiaoce.zhiguang.user.service.IUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

/**
 * UserProfileServiceImpl
 * <p>
 * 用户简介相关业务实现类
 *
 * @author 小策
 * @date 2026/1/20 16:47
 */
@Service
@RequiredArgsConstructor
public class UserProfileServiceImpl extends ServiceImpl<UsersMapper, Users> implements IUserProfileService{

    private final IUserService userService;

/**
 * 更新用户个人资料
 * @param userId 用户ID
 * @param request 包含需要更新的个人资料字段
 * @return ProfileResponse 更新后的用户个人资料响应对象
 * @throws BusinessException 当用户不存在或未提供任何更新字段时抛出
 */
    @Override
    @Transactional
    public ProfileResponse updateProfile(long userId, ProfilePatchRequest request) {
    // 根据用户ID查询用户信息，如果不存在则抛出异常
        Users user = lambdaQuery().eq(Users::getId, userId).oneOpt().orElseThrow(
                () -> new BusinessException(ErrorCode.IDENTIFIER_NOT_FOUND, "用户不存在"));
        // 至少要提交一个字段，否则属于无效请求
        boolean hasAnyField = request.nickname() != null || request.bio() != null || request.gender() != null
                || request.birthday() != null || request.zgId() != null || request.school() != null
                || request.tagJson() != null;
        if (!hasAnyField) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "未提交任何更新字段");
        }
        String zgId = user.getZgId();
        if (zgId != null && !zgId.isBlank()) {
            userService.existsByZgIdExceptId(zgId, userId);
        }
        // 2. 执行动态 SQL 更新
        boolean success = lambdaUpdate()
                .eq(Users::getId, userId) // 定位用户
                // 只有当 request 中的字段不为 null 时，才执行 set 更新
                .set(request.nickname() != null, Users::getNickname, request.nickname())
                .set(request.bio() != null, Users::getBio, request.bio())
                .set(request.gender() != null, Users::getGender, request.gender())
                .set(request.birthday() != null, Users::getBirthday, request.birthday())
                .set(request.zgId() != null, Users::getZgId, request.zgId())
                .set(request.school() != null, Users::getSchool, request.school())
                .set(request.tagJson() != null, Users::getTagsJson, request.tagJson())
                .set(Users::getUpdatedAt, LocalDateTime.now()) // 记录更新时间
                .update();
        if (!success) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "个人资料更新失败");
        }
        Users userUpdate = lambdaQuery().eq(Users::getId, userId).oneOpt().orElseThrow(
                () -> new BusinessException(ErrorCode.IDENTIFIER_NOT_FOUND, "用户不存在"));
        return ProfileResponse.fromEntity(userUpdate);
    }

/**
 * 更新用户头像信息
 * 该方法使用事务注解，确保操作的原子性
 *
 * @param userId 用户ID
 * @param url 新的头像URL地址
 * @return ProfileResponse 包含更新后用户信息的响应对象
 * @throws BusinessException 当用户不存在、头像链接为空、格式不合法或更新失败时抛出
 */
    @Override
    @Transactional
    public ProfileResponse updateAvatar(long userId, String url) {
    // 根据用户ID查询用户信息，如果用户不存在则抛出异常
        Users user = lambdaQuery().eq(Users::getId, userId).oneOpt().orElseThrow(() ->
                new BusinessException(ErrorCode.IDENTIFIER_NOT_FOUND, "用户不存在"));
    // 检查头像链接是否为空
        if (!StringUtils.hasText(url)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "头像链接不能为空");
        }
        // 简单的正则：必须以 http(s) 开头，通常以常见图片后缀结束
        String regex = "^(https?|ftp)://[^\\s/$.?#].[^\\s]*$";
        if (!url.matches(regex)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "头像链接格式不合法");
        }
        boolean success = lambdaUpdate().eq(Users::getId, userId).set(Users::getAvatar, url).update();
        if (!success) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "头像更新失败");
        }
        Users userUpdate = this.getBaseMapper().selectById(user.getId());
        return ProfileResponse.fromEntity(userUpdate);
    }
}
