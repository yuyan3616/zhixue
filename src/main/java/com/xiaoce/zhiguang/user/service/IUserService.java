package com.xiaoce.zhiguang.user.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.xiaoce.zhiguang.user.domain.po.Users;

import java.util.List;
import java.util.Optional;

/**
 * 用户服务接口
 */
public interface IUserService extends IService<Users> {

    /**
     * 根据手机号查询用户
     */
    Optional<Users> findByPhone(String phone);

    /**
     * 根据邮箱查询用户
     */
    Optional<Users> findByEmail(String email);

    /**
     * 根据ID查询用户
     */
    Optional<Users> findById(Long id);


    /**
     * 检查手机号是否已存在
     */
    boolean existsByPhone(String phone);

    /**
     * 检查邮箱是否已存在
     */
    boolean existsByEmail(String email);

    /**
     * 插入新用户信息
     */
    void insert(Users user);

    /**
     * 更新用户密码
     */
    void updatePassword(Long id, String passwordHash);

    /**
     * 更新用户资料
     */
    void updateProfile(Users user);

    /**
     * 检查知光ID是否存在（排除特定用户ID）
     */
    boolean existsByZgIdExceptId(String zgId, Long excludeId);

    /**
     * 批量查询
     */
    List<Users> listByIds(List<Long> ids);


}