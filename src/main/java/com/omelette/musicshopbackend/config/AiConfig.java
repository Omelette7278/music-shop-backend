package com.omelette.musicshopbackend.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * AI 相关配置。
 *
 * <p>Spring AI 会根据 {@code spring.ai.openai.*} 自动装配 {@link ChatModel}
 * （当前指向 DeepSeek 的 OpenAI 兼容端点），这里基于它构造统一的 {@link ChatClient}，
 * 供各 AI 能力（自然语言搜索等）复用。
 */
@Configuration
public class AiConfig {

    @Bean
    public ChatClient chatClient(ChatModel chatModel) {
        return ChatClient.builder(chatModel).build();
    }
}
