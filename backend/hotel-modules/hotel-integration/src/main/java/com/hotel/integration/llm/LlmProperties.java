package com.hotel.integration.llm;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 大模型接入配置。未同时配置 apiKey 与 apiUrl 时不请求远端。
 */
@Data
@Component
@ConfigurationProperties(prefix = "hotel.llm")
public class LlmProperties {

    private boolean enabled = true;
    private String apiKey;
    private String apiUrl;
    /** 写入请求体，供兼容 OpenAI 风格的网关使用 */
    private String model = "gpt-4o-mini";
}
