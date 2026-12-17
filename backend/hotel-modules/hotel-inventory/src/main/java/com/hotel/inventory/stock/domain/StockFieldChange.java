package com.hotel.inventory.stock.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class StockFieldChange {

    private String field;
    private String label;
    private String before;
    private String after;
}
