package com.hotel.inventory.stock.domain;

import com.hotel.common.core.page.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 台账分页条件。lowStock=true 时只查 quantity &lt; safety_qty。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class StockQuery extends PageQuery {

    private String itemName;
    private String kind;
    private String kindName;
    private Integer preciousFlag;
    private Boolean lowStock;
}
