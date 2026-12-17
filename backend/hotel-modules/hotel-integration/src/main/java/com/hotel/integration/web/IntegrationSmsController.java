package com.hotel.integration.web;

import com.hotel.common.core.domain.R;
import com.hotel.integration.sms.SmsClient;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 短信联调。正式告警由库存模块直接调用 SmsClient，不经过本接口。
 */
@RestController
@RequestMapping("/api/integration/sms")
@RequiredArgsConstructor
public class IntegrationSmsController {

    private final SmsClient smsClient;

    @PostMapping("/test")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Void> test(@Valid @RequestBody SmsTestRequest request) {
        smsClient.send(request.getMobile(), request.getContent());
        return R.ok();
    }

    @Data
    public static class SmsTestRequest {
        @NotBlank(message = "手机号不能为空")
        private String mobile;
        @NotBlank(message = "短信内容不能为空")
        private String content;
    }
}
