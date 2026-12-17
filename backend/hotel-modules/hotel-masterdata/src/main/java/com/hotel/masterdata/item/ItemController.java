package com.hotel.masterdata.item;

import com.hotel.common.core.domain.R;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 物料主数据：品名、别名、贵重/重点、参考单价、种类（食材/办公）。
 */
@RestController
@RequestMapping("/api/master/items")
public class ItemController {

    @GetMapping("/ping")
    public R<String> ping() {
        return R.ok("hotel-masterdata:item");
    }
}
