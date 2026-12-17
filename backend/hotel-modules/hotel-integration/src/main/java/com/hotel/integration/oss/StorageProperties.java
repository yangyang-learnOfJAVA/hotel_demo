package com.hotel.integration.oss;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 本地文件目录。返回给业务的访问路径固定为 /files/**。
 */
@Data
@Component
@ConfigurationProperties(prefix = "hotel.storage")
public class StorageProperties {

    private String localDir = "./uploads";
}
