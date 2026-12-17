package com.hotel.inventory.inbound.domain;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 可编辑字段；抵扣税金额、税额、送货单金额、抵扣税单价由服务层按数量、送货单单价和税率重算。 */
@Data
public class StockInboundUpdateRequest {

    private String categoryName;
    private String estimateLabel;
    private String supplierName;
    private LocalDate inboundDate;
    private String departmentName;
    private String materialName;
    private String spec;
    private String unit;
    private BigDecimal quantity;
    private String checker;
    private String receiver;
    private String taxRate;
    private BigDecimal receiptUnitPrice;
    private String inboundNo;
    private String invoiceType;
    private String planNo;
    private String remark;
}
