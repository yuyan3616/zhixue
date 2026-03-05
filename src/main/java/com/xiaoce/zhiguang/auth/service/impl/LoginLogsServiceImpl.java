package com.xiaoce.zhiguang.auth.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.xiaoce.zhiguang.auth.domain.po.LoginLogs;
import com.xiaoce.zhiguang.auth.mapper.LoginLogsMapper;
import com.xiaoce.zhiguang.auth.service.ILoginLogsService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * <p>
 * 登录日志表 服务实现类
 * </p>
 *
 * @author 小策
 * @since 2026-01-13
 */
@Service
public class LoginLogsServiceImpl extends ServiceImpl<LoginLogsMapper, LoginLogs> implements ILoginLogsService {


/**
 * 保存登录日志的方法
 * @param userId 用户ID
 * @param identify 用户标识
 * @param ip IP地址
 * @param userAgent 用户代理信息
 * @param channel 渠道:password,email
 * @param status 登录状态
 */
    @Override
    @Transactional
    public void saveLoginLogs(Long userId, String identify, String ip, String userAgent, String channel, String status) {
        LoginLogs login = LoginLogs.builder()
                        .userId(userId)
                        .identifier(identify)
                        .ip(ip)
                        .userAgent(userAgent)
                        .channel(channel)
                        .status(status)
                        .createdAt(Instant.now())
                .build();
        this.save(login);
    }
}
