package com.hotel.inventory.alert;

import com.hotel.common.core.domain.R;
import com.hotel.common.core.page.PageResult;
import com.hotel.inventory.alert.domain.AlertQuery;
import com.hotel.inventory.alert.domain.InvAlertLog;
import com.hotel.inventory.alert.service.AlertService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 低于安全库存时短信告警。发送走 hotel-integration.SmsClient；手机号在用品台账上配置。
 */
@RestController
@RequestMapping("/api/inventory/alerts")
@RequiredArgsConstructor
public class SafetyStockAlertController {

    private final AlertService alertService;

    @GetMapping
    public R<PageResult<InvAlertLog>> page(AlertQuery query) {
        return R.ok(alertService.page(query));
    }
}
