package com.hotel.inventory.stock;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotel.common.core.page.PageResult;
import com.hotel.inventory.approval.InventoryApprovalService;
import com.hotel.inventory.stock.domain.InvItem;
import com.hotel.inventory.stock.domain.StockQuery;
import com.hotel.inventory.stock.mapper.InvItemMapper;
import com.hotel.inventory.stock.mapper.InvStockChangeLogMapper;
import com.hotel.inventory.stock.mapper.InvStockLedgerMapper;
import com.hotel.inventory.stock.mapper.InvStockTxnMapper;
import com.hotel.inventory.stock.service.impl.StockServiceImpl;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StockServicePageTest {

    @Test
    @SuppressWarnings("unchecked")
    void blankKindNameFilterDoesNotCauseNullPointer() {
        InvItemMapper itemMapper = mock(InvItemMapper.class);
        Page<InvItem> empty = new Page<InvItem>(1, 10);
        empty.setTotal(0);
        empty.setRecords(List.of());
        when(itemMapper.selectPage(any(Page.class), any(Wrapper.class))).thenReturn(empty);
        StockServiceImpl service = new StockServiceImpl(
                itemMapper,
                mock(InvStockTxnMapper.class),
                mock(InvStockLedgerMapper.class),
                mock(InvStockChangeLogMapper.class),
                mock(InventoryApprovalService.class),
                new ObjectMapper()
        );
        StockQuery query = new StockQuery();
        query.setPageNum(1);
        query.setPageSize(10);

        PageResult<InvItem> result = assertDoesNotThrow(() -> service.page(query));
        assertEquals(0, result.getTotal());
    }
}
