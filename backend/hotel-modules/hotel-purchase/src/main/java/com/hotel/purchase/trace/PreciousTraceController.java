package com.hotel.purchase.trace;

import com.hotel.common.core.domain.R;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/purchase/precious-trace")
@RequiredArgsConstructor
public class PreciousTraceController {
    private final PreciousTraceService service;

    @GetMapping
    public R<PreciousTraceBoard> board(@RequestParam String date) {
        return R.ok(service.board(date));
    }
}
