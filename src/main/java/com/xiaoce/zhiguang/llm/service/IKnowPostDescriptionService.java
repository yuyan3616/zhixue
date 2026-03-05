package com.xiaoce.zhiguang.llm.service;

/**
 * KnowPostDescriptionService
 * <p>
 * 这是一个服务接口，用于处理和生成帖子描述信息的相关功能
 * 该接口定义了生成描述信息的方法规范
 *
 * @author 小策
 * @date 2026/2/8 15:38
 */
public interface IKnowPostDescriptionService {

/**
 * 生成描述信息的方法
 * 根据输入的内容生成相应的描述信息
 *  该方法接收一个字符串参数，处理后返回描述信息
 * @param content 输入的内容字符串，用于生成描述
 * @return 返回生成的描述信息字符串
 */
    String generateDescription(String content);
}
