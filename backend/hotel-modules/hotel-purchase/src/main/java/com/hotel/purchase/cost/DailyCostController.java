package com.hotel.purchase.cost;

import com.hotel.common.core.domain.R;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/purchase/costs")
@RequiredArgsConstructor
public class DailyCostController {
    private final DailyCostService service;

    @GetMapping("/ping")
    public R<String> ping() {
        return R.ok("hotel-purchase:cost");
    }

    @GetMapping
    public R<DailyCostService.Report> report(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return R.ok(service.report(date));
    }

    @GetMapping("/export")
    public void export(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date, HttpServletResponse response) throws IOException {
        var report = service.report(date);
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition", "attachment; filename=daily-cost-" + date + ".xlsx");
        service.export(report, response.getOutputStream());
    }
}
