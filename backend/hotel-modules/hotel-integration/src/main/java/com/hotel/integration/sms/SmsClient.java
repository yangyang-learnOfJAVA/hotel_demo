package com.hotel.integration.sms;

/**
 * 短信网关。安全库存告警只依赖本接口；手机号在库存模块配置。
 */
public interface SmsClient {

    void send(String mobile, String content);
}
