package com.hotel.web;

import com.hotel.common.core.domain.R;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 启动探活。业务接口不要写在 hotel-admin。
 */
@RestController
@RequestMapping("/api/health")
public class HealthController {

    @GetMapping
    public R<Map<String, String>> health() {
        return R.ok(Map.of("status", "UP", "app", "hotel-admin"));
    }
}
