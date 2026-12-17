package com.hotel.purchase.allocation;

import com.hotel.common.core.domain.R;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/purchase/allocations")
@RequiredArgsConstructor
public class KitchenAllocationController {
    private final KitchenAllocationService service;

    @GetMapping("/ping")
    public R<String> ping() {
        return R.ok("hotel-purchase:allocation");
    }

    @GetMapping
    public R<KitchenAllocationService.PageBoard> page(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "false") boolean remainingOnly,
            @RequestParam(required = false) Long stationId,
            @RequestParam(required = false) String supplier,
            @RequestParam(required = false) String allocationStatus) {
        return R.ok(service.page(date, pageNum, pageSize, keyword, remainingOnly,
                stationId, supplier, allocationStatus));
    }

    @PutMapping("/{lineId}")
    public R<Void> save(@PathVariable long lineId, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                        @RequestBody KitchenAllocationService.SaveRequest request) {
        service.save(date, lineId, request);
        return R.ok();
    }
}
