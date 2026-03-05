package com.xiaoce.zhiguang.relation.service.impl;

import com.xiaoce.zhiguang.relation.domain.po.Outbox;
import com.xiaoce.zhiguang.relation.mapper.OutboxMapper;
import com.xiaoce.zhiguang.relation.service.IOutboxService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;

/**
 * <p>
 * 本地消息发件箱表 服务实现类
 * </p>
 *
 * @author 小策
 * @since 2026-01-26
 */
@Service
public class OutboxServiceImpl extends ServiceImpl<OutboxMapper, Outbox> implements IOutboxService {

}
