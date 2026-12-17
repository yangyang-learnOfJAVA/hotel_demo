package com.hotel.inventory.inbound;

import com.hotel.common.core.domain.R;
import com.hotel.common.core.page.PageResult;
import com.hotel.inventory.inbound.domain.InvStockInbound;
import com.hotel.inventory.inbound.domain.InvStockInboundChangeLog;
import com.hotel.inventory.inbound.domain.StockInboundQuery;
import com.hotel.inventory.inbound.domain.StockInboundUpdateRequest;
import com.hotel.inventory.inbound.service.StockInboundService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 用品库存下的“供应商入库明细”页签。仅管理员、仓管可访问（由 SecurityConfig 管理）。
 */
@RestController
@RequestMapping("/api/inventory/stock-inbounds")
@RequiredArgsConstructor
public class StockInboundController {

    private final StockInboundService service;

    @GetMapping
    public R<PageResult<InvStockInbound>> page(StockInboundQuery query) {
        return R.ok(service.page(query));
    }

    @GetMapping("/summary")
    public R<StockInboundService.InboundSummary> summary(
            StockInboundQuery query, @RequestParam(defaultValue = "day") String groupBy) {
        return R.ok(service.summary(query, groupBy));
    }

    @GetMapping("/options")
    public R<StockInboundService.InboundOptions> options() {
        return R.ok(service.options());
    }

    @PutMapping("/{id}")
    public R<InvStockInbound> update(@PathVariable Long id, @RequestBody StockInboundUpdateRequest request) {
        return R.ok(service.update(id, request));
    }

    @GetMapping("/{id}/logs")
    public R<List<InvStockInboundChangeLog>> logs(@PathVariable Long id) {
        return R.ok(service.logs(id));
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<Integer> importExcel(@RequestParam("file") MultipartFile file) {
        return R.ok(service.importExcel(file));
    }
}
