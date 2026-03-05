package com.xiaoce.zhiguang.llm.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * LlmConfig
 * <p>
 * 该类用于配置大语言模型相关的Bean，提供ChatClient实例
 *
 * @author 小策
 * @date 2026/2/8 15:35
 */
@Configuration
public class LlmConfig {

    /**
     * 创建并配置ChatClient Bean
     *
     * @param chatModel 通过@Qualifier注解指定使用名为"deepseekChatModel"的ChatModel实例
     * @return 返回一个配置好的ChatClient实例，用于与语言模型进行交互
     */
    @Bean // 将此方法的返回值注册为一个Spring Bean
    public ChatClient chatClient(@Qualifier("deepSeekChatModel")ChatModel chatModel){
        // 使用ChatModel构建器创建ChatClient实例
        return ChatClient.builder(chatModel).build();
    }

}
