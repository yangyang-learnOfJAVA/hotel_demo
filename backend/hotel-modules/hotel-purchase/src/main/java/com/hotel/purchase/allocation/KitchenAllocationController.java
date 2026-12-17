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
    public R<KitchenAllocationService.Board> board(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return R.ok(service.board(date));
    }

    @PutMapping("/{lineId}")
    public R<Void> save(@PathVariable long lineId, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                        @RequestBody KitchenAllocationService.SaveRequest request) {
        service.save(date, lineId, request);
        return R.ok();
    }
}
