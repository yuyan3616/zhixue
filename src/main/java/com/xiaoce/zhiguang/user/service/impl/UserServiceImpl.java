package com.xiaoce.zhiguang.user.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Assert;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.xiaoce.zhiguang.common.exception.BusinessException;
import com.xiaoce.zhiguang.common.exception.ErrorCode;
import com.xiaoce.zhiguang.user.domain.po.Users;
import com.xiaoce.zhiguang.user.mapper.UsersMapper;
import com.xiaoce.zhiguang.user.service.IUserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Service
public class UserServiceImpl extends ServiceImpl<UsersMapper, Users> implements IUserService {

    @Override
    @Transactional(readOnly = true)
    public Optional<Users> findByPhone(String phone) {
        Assert.notNull(phone, "手机号不能为空");
        return lambdaQuery().eq(Users::getPhone, phone).oneOpt();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Users> findByEmail(String email) {
        Assert.notNull(email, "邮箱不能为空");
        return lambdaQuery().eq(Users::getEmail, email).oneOpt();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Users> findById(Long id) {
        Assert.notNull(id, "用户ID不能为空");
        return Optional.ofNullable(getById(id));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByPhone(String phone) {
        Assert.notNull(phone, "手机号不能为空");
        return lambdaQuery().eq(Users::getPhone, phone).count() > 0;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByEmail(String email) {
        Assert.notNull(email, "邮箱不能为空");
        return lambdaQuery().eq(Users::getEmail, email).count() > 0;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void insert(Users user) {
        if (Objects.isNull(user)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "用户信息不能为空");
        }
        boolean success = save(user);
        if (!success) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "用户信息保存失败");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updatePassword(Long id, String passwordHash) {
        if (Objects.isNull(id) || Objects.isNull(passwordHash)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "用户ID或密码不能为空");
        }
        boolean success = lambdaUpdate()
                .eq(Users::getId, id)
                .set(Users::getPasswordHash, passwordHash)
                .update();

        if (!success) {
            throw new BusinessException(ErrorCode.IDENTIFIER_NOT_FOUND, "用户不存在，密码更新失败");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateProfile(Users user) {
        if (user == null || user.getId() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "用户ID不能为空");
        }

        boolean success = lambdaUpdate().eq(Users::getId, user.getId())
                .set(user.getNickname() != null, Users::getNickname, user.getNickname())
                .set(user.getAvatar() != null, Users::getAvatar, user.getAvatar())
                .set(user.getGender() != null, Users::getGender, user.getGender())
                .set(user.getBirthday() != null, Users::getBirthday, user.getBirthday())
                .set(user.getBio() != null, Users::getBio, user.getBio())
                .update();

        if (!success) {
            throw new BusinessException(ErrorCode.IDENTIFIER_NOT_FOUND, "用户资料更新失败");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByZgIdExceptId(String zgId, Long excludeId) {
        Assert.notNull(zgId, "知光ID不能为空");
        Assert.notNull(excludeId, "排除的用户ID不能为空");
        return lambdaQuery().eq(Users::getZgId, zgId).ne(Users::getId, excludeId).count() > 0;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Users> listByIds(List<Long> ids) {
        Assert.notNull(ids, "用户ID列表不能为空");
        return super.listByIds(ids);
    }
}