package com.hotel.integration.sms;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 短信通道。provider=logging 为本地默认；aliyun 为生产骨架。
 */
@Data
@Component
@ConfigurationProperties(prefix = "hotel.sms")
public class SmsProperties {

    /** logging | aliyun */
    private String provider = "logging";
    private String signName;
    private String templateCode;
    private String accessKeyId;
    private String accessKeySecret;
}
