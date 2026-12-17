package com.hotel.inventory.alert.domain;

import com.hotel.common.core.page.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class AlertQuery extends PageQuery {

    private String itemName;
    private String mobile;
    /** SUCCESS / FAIL */
    private String sendStatus;
}
