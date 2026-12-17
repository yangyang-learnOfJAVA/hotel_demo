package com.hotel.inventory.alert.service;

import com.hotel.common.core.page.PageResult;
import com.hotel.inventory.alert.domain.AlertQuery;
import com.hotel.inventory.alert.domain.InvAlertLog;

public interface AlertService {

    /**
     * 扫描低于安全库存且配了手机号的启用用品。
     * 距上次告警满 24 小时才再发；库存回到安全值后清除冷却。
     */
    void scanAndAlert();

    PageResult<InvAlertLog> page(AlertQuery query);
}
