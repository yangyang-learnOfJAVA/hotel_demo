package com.hotel.masterdata.unit;

import com.hotel.common.constant.Constants;
import com.hotel.common.core.domain.R;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 单位换算。默认 2 斤 = 1 公斤，其它单位在本模块维护。
 */
@RestController
@RequestMapping("/api/master/units")
public class UnitConvertController {

    @GetMapping("/ping")
    public R<Map<String, Integer>> ping() {
        return R.ok(Map.of("jinPerKilogram", Constants.JIN_PER_KILOGRAM));
    }
}
