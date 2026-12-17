package com.hotel.purchase.cost;

import com.hotel.common.core.domain.R;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 日成本：全店 = 送货单金额；厨房 = 手填分发数量 × 单价。只读查询与导出。
 */
@RestController
@RequestMapping("/api/purchase/costs")
public class DailyCostController {

    @GetMapping("/ping")
    public R<String> ping() {
        return R.ok("hotel-purchase:cost");
    }
}
