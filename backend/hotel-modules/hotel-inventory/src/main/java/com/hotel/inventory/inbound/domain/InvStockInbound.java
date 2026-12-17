package com.hotel.inventory.inbound.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 供应商入库明细（inv_stock_inbound）。一行对应来源工作簿中的一条原料入库记录。
 * 日期、数量、送货单单价、税率等输入字段可编辑；金额及抵扣税单价由系统重算。
 */
@Data
@TableName("inv_stock_inbound")
public class InvStockInbound {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String categoryName;
    private String estimateLabel;
    private String supplierName;
    private LocalDate inboundDate;
    private String departmentName;
    private String materialName;
    private String spec;
    private String unit;
    private BigDecimal quantity;
    /** 送货单价 / 抵扣税单价 */
    private BigDecimal taxExcludedUnitPrice;
    /** 抵扣税金额（不含税金额） */
    private BigDecimal taxExcludedAmount;
    private String checker;
    private String receiver;
    private String taxRate;
    private BigDecimal receiptUnitPrice;
    private BigDecimal taxAmount;
    /** 送货单金额（含税金额） */
    private BigDecimal receiptAmount;
    private String inboundNo;
    private String invoiceType;
    private String planNo;
    private String remark;
    private String period;
    private String sourceKey;
    private String sourceSheet;
    private Integer sourceRow;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private String updateBy;
}
