package com.hotel.inventory.stock.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 用品进销存月报的原始快照。读取“用品进销存”工作表，保留每个来源行的
 * 数量、单价和金额；不直接参与当前库存的自动重算。
 */
@Data
@TableName("inv_stock_ledger")
public class InvStockLedger {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long itemId;
    private String period;
    private String sourceKey;
    private String sourceSheet;
    private Integer sourceRow;
    private String serialNo;
    private String itemName;
    private String categoryName;
    private String inboundDate;
    private String location;
    private String supplier;
    private String unit;
    private BigDecimal openingQty;
    private BigDecimal openingPrice;
    private BigDecimal openingAmount;
    private BigDecimal purchaseQty;
    private BigDecimal purchasePrice;
    private BigDecimal purchaseAmount;
    private BigDecimal issueQty;
    private BigDecimal issuePrice;
    private BigDecimal issueAmount;
    private BigDecimal transferQty;
    private BigDecimal transferPrice;
    private BigDecimal transferAmount;
    private BigDecimal profitLossQty;
    private BigDecimal profitLossPrice;
    private BigDecimal profitLossAmount;
    private BigDecimal closingQty;
    private BigDecimal closingPrice;
    private BigDecimal closingAmount;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
