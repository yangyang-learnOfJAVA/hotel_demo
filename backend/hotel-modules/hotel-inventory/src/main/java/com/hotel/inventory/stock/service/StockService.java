package com.hotel.inventory.stock.service;

import com.hotel.common.core.page.PageQuery;
import com.hotel.common.core.page.PageResult;
import com.hotel.inventory.stock.domain.InboundRequest;
import com.hotel.inventory.stock.domain.InvItem;
import com.hotel.inventory.stock.domain.InvStockTxn;
import com.hotel.inventory.stock.domain.StockQuery;
import com.hotel.inventory.stock.domain.StockSaveRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;

public interface StockService {

    PageResult<InvItem> page(StockQuery query);

    InvItem get(Long id);

    InvItem create(StockSaveRequest request);

    InvItem update(Long id, StockSaveRequest request);

    /** 数量必须大于 0。增加账面并记一条 IN 流水。 */
    InvItem inbound(Long id, InboundRequest request);

    PageResult<InvStockTxn> pageTxns(Long itemId, PageQuery page);

    int importExcel(MultipartFile file);

    void writeTemplate(HttpServletResponse response);
}
