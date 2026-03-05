package com.xiaoce.zhiguang.user.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.xiaoce.zhiguang.user.domain.dto.ProfilePatchRequest;
import com.xiaoce.zhiguang.user.domain.po.Users;
import com.xiaoce.zhiguang.user.domain.vo.ProfileResponse;
import jakarta.validation.Valid;

/**
 * IUserProfileService
 * <p>
 * 用户简介相关业务接口
 *
 * @author 小策
 * @date 2026/1/20 16:46
 */
public interface IUserProfileService  extends IService<Users> {

    ProfileResponse updateProfile(long userId, @Valid ProfilePatchRequest request);

    ProfileResponse updateAvatar(long userId, String url);
}
