package com.hotel.integration.sms.support;

import com.hotel.common.exception.BizException;
import com.hotel.integration.sms.SmsClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 本地默认通道：只打日志，视为发送成功，方便联调告警。
 */
@Slf4j
@Primary
@Service
@ConditionalOnProperty(prefix = "hotel.sms", name = "provider", havingValue = "logging", matchIfMissing = true)
public class LoggingSmsClient implements SmsClient {

    @Override
    public void send(String mobile, String content) {
        if (!StringUtils.hasText(mobile)) {
            throw new BizException("手机号不能为空");
        }
        if (!StringUtils.hasText(content)) {
            throw new BizException("短信内容不能为空");
        }
        log.info("SMS sent mobile={} content={}", mobile.trim(), content.trim());
    }
}
