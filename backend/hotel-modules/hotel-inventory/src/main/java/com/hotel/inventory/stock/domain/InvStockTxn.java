package com.hotel.inventory.stock.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.hotel.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 库存流水 inv_stock_txn。表无 update 字段，覆盖父类避免写入不存在的列。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_stock_txn")
public class InvStockTxn extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long itemId;
    /** IN 入库，OUT_APPLY 申领，ADJUST 调整 */
    private String txnType;
    /** 变动数量，正数；方向由 txnType 表达 */
    private BigDecimal qty;
    private BigDecimal qtyBefore;
    private BigDecimal qtyAfter;
    private Long bizId;
    private String bizNo;
    private String remark;

    @JsonIgnore
    @TableField(exist = false)
    private LocalDateTime updateTime;
    @JsonIgnore
    @TableField(exist = false)
    private String updateBy;
}
