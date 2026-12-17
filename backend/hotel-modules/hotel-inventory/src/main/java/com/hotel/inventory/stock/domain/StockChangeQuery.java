package com.hotel.inventory.stock.domain;

import com.hotel.common.core.page.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class StockChangeQuery extends PageQuery {

    private Long itemId;
    private String status;
}
