package com.hotel.integration.sms.support;

import com.hotel.common.exception.BizException;
import com.hotel.integration.sms.SmsClient;
import com.hotel.integration.sms.SmsProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 阿里云短信骨架。生产替换：接入 Dysmsapi，使用 hotel.sms 的 access-key、sign-name、template-code。
 * 当前未接 SDK，只打日志并视为发送成功。
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "hotel.sms", name = "provider", havingValue = "aliyun")
public class AliyunSmsClient implements SmsClient {

    private final SmsProperties properties;

    @Override
    public void send(String mobile, String content) {
        if (!StringUtils.hasText(mobile)) {
            throw new BizException("手机号不能为空");
        }
        if (!StringUtils.hasText(content)) {
            throw new BizException("短信内容不能为空");
        }
        // 生产替换：用 properties 的密钥与模板调用阿里云 SendSms，不要在业务模块里直接引 SDK
        log.info("SMS sent (aliyun skeleton, 生产替换) mobile={} sign={} template={} content={}",
                mobile.trim(), properties.getSignName(), properties.getTemplateCode(), content.trim());
    }
}
