package com.hotel.purchase.allocation;

import com.hotel.common.core.domain.R;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 分给各厨房的数量：仅手工录入，禁止按申购比例自动拆。
 */
@RestController
@RequestMapping("/api/purchase/allocations")
public class KitchenAllocationController {

    @GetMapping("/ping")
    public R<String> ping() {
        return R.ok("hotel-purchase:allocation");
    }
}
