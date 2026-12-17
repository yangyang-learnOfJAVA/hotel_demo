package com.hotel.integration.config;

import com.hotel.integration.oss.support.LocalFileStorage;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 将 /files/** 映射到本地存储目录，与 FileStorage 返回的相对路径一致。
 */
@Configuration
@RequiredArgsConstructor
public class IntegrationWebConfig implements WebMvcConfigurer {

    private final LocalFileStorage fileStorage;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String location = fileStorage.root().toUri().toString();
        if (!location.endsWith("/")) {
            location = location + "/";
        }
        registry.addResourceHandler("/files/**").addResourceLocations(location);
    }
}
