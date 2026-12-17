package com.hotel.inventory.stock.service;

import com.hotel.common.core.page.PageQuery;
import com.hotel.common.core.page.PageResult;
import com.hotel.inventory.stock.domain.InboundRequest;
import com.hotel.inventory.stock.domain.InvItem;
import com.hotel.inventory.stock.domain.InvStockTxn;
import com.hotel.inventory.stock.domain.InvStockChangeLog;
import com.hotel.inventory.stock.domain.InvStockLedger;
import com.hotel.inventory.stock.domain.StockChangeDecision;
import com.hotel.inventory.stock.domain.StockChangeQuery;
import com.hotel.inventory.stock.domain.StockLedgerQuery;
import com.hotel.inventory.stock.domain.StockQuery;
import com.hotel.inventory.stock.domain.StockSaveRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;

public interface StockService {

    PageResult<InvItem> page(StockQuery query);

    InvItem get(Long id);

    InvItem create(StockSaveRequest request);

    /** 普通用品立即修改并记日志；贵重用品修改提交审批。 */
    InvItem update(Long id, StockSaveRequest request);

    /** 数量必须大于 0。增加账面并记一条 IN 流水。 */
    InvItem inbound(Long id, InboundRequest request);

    PageResult<InvStockTxn> pageTxns(Long itemId, PageQuery page);

    int importExcel(MultipartFile file);

    void writeTemplate(HttpServletResponse response);

    PageResult<InvStockLedger> pageLedger(StockLedgerQuery query);

    PageResult<InvStockChangeLog> pageChangeLogs(StockChangeQuery query);

    /** 管理员初审或采购复核用品修改。贵重用品终审通过后才写回库存资料。 */
    InvStockChangeLog reviewChange(Long id, StockChangeDecision decision);
}
