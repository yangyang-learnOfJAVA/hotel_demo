package com.hotel.inventory.alert;

import com.hotel.inventory.alert.service.AlertService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 每 10 分钟扫一次低库存。扣减后的即时检查不是主路径。
 */
@Component
@RequiredArgsConstructor
public class SafetyStockAlertJob {

    private final AlertService alertService;

    @Scheduled(cron = "0 */10 * * * ?")
    public void scanAndAlert() {
        alertService.scanAndAlert();
    }
}
