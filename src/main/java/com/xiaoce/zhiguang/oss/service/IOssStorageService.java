package com.xiaoce.zhiguang.oss.service;

import com.xiaoce.zhiguang.oss.domain.dto.StoragePresignRequest;
import com.xiaoce.zhiguang.oss.domain.vo.StoragePresignResponse;
import jakarta.validation.Valid;

/**
 * IOssStorageService
 * <p>
 * “开临时通行证”（让前端直传）和 “亲自搬运”（帮后端上传头像）的接口
 *
 * @author 小策
 * @date 2026/1/20 13:46
 */
public interface IOssStorageService {
    StoragePresignResponse createPresign(@Valid StoragePresignRequest request, long userId);
}
