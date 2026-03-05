package com.xiaoce.zhiguang.auth.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.xiaoce.zhiguang.auth.domain.po.LoginLogs;

/**
 * <p>
 * 登录日志表 服务类
 * </p>
 *
 * @author 小策
 * @since 2026-01-13
 */
public interface ILoginLogsService extends IService<LoginLogs> {
    void saveLoginLogs(Long userId ,  String identify,
                       String ip , String userAgent , String channel ,String status);

}
