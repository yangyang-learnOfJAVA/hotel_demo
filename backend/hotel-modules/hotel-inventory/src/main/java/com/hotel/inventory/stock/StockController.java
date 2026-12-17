package com.hotel.inventory.stock;

import com.hotel.common.core.domain.R;
import com.hotel.common.core.page.PageQuery;
import com.hotel.common.core.page.PageResult;
import com.hotel.inventory.inbound.service.StockInboundService;
import com.hotel.inventory.stock.domain.InboundRequest;
import com.hotel.inventory.stock.domain.InvItem;
import com.hotel.inventory.stock.domain.InvStockChangeLog;
import com.hotel.inventory.stock.domain.InvStockLedger;
import com.hotel.inventory.stock.domain.InvStockTxn;
import com.hotel.inventory.stock.domain.StockChangeDecision;
import com.hotel.inventory.stock.domain.StockChangeQuery;
import com.hotel.inventory.stock.domain.StockLedgerQuery;
import com.hotel.inventory.stock.domain.StockQuery;
import com.hotel.inventory.stock.domain.StockSaveRequest;
import com.hotel.inventory.stock.service.StockService;
import com.hotel.inventory.support.SupplierInboundExcelReader;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * 用品库存台账。用种类区分食材/厨房 vs 办公用品，可同一页面筛选。
 */
@RestController
@RequestMapping("/api/inventory/stocks")
@RequiredArgsConstructor
public class StockController {

    private final StockService stockService;
    private final StockInboundService stockInboundService;

    @GetMapping
    public R<PageResult<InvItem>> page(StockQuery query) {
        return R.ok(stockService.page(query));
    }

    @GetMapping("/template")
    public void template(HttpServletResponse response) {
        stockService.writeTemplate(response);
    }

    @GetMapping("/ledger")
    public R<PageResult<InvStockLedger>> ledger(StockLedgerQuery query) {
        return R.ok(stockService.pageLedger(query));
    }

    @GetMapping("/change-logs")
    public R<PageResult<InvStockChangeLog>> changeLogs(StockChangeQuery query) {
        return R.ok(stockService.pageChangeLogs(query));
    }

    @PatchMapping("/change-logs/{id}/approval")
    public R<InvStockChangeLog> reviewChange(@PathVariable Long id,
                                              @RequestBody StockChangeDecision request) {
        return R.ok(stockService.reviewChange(id, request));
    }

    @GetMapping("/{id}")
    public R<InvItem> get(@PathVariable Long id) {
        return R.ok(stockService.get(id));
    }

    @GetMapping("/{id}/txns")
    public R<PageResult<InvStockTxn>> txns(@PathVariable Long id, PageQuery page) {
        return R.ok(stockService.pageTxns(id, page));
    }

    @PostMapping
    public R<InvItem> create(@Valid @RequestBody StockSaveRequest request) {
        return R.ok(stockService.create(request));
    }

    @PutMapping("/{id}")
    public R<InvItem> update(@PathVariable Long id, @Valid @RequestBody StockSaveRequest request) {
        return R.ok(stockService.update(id, request));
    }

    @PostMapping("/{id}/inbound")
    public R<InvItem> inbound(@PathVariable Long id, @Valid @RequestBody InboundRequest request) {
        return R.ok(stockService.inbound(id, request));
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<Integer> importExcel(@RequestParam("file") MultipartFile file) {
        if (file != null && !file.isEmpty()) {
            try {
                byte[] bytes = file.getBytes();
                if (SupplierInboundExcelReader.isInboundWorkbook(bytes)) {
                    return R.ok(stockInboundService.importWorkbook(bytes));
                }
            } catch (IOException ignored) {
                // Fall through so StockService reports the usual upload error.
            }
        }
        return R.ok(stockService.importExcel(file));
    }
}
