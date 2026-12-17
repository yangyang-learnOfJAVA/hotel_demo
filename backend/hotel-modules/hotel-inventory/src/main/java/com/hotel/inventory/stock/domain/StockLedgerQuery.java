package com.hotel.inventory.stock.domain;

import com.hotel.common.core.page.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class StockLedgerQuery extends PageQuery {

    private String period;
    private String itemName;
}
