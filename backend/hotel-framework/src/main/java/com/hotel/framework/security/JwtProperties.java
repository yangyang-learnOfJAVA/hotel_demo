package com.hotel.framework.security;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "hotel.jwt")
public class JwtProperties {

    /** HMAC 密钥，生产环境务必改成足够长的随机串 */
    private String secret;
    /** 过期小时 */
    private long expireHours = 24;
}
