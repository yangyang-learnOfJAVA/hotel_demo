package com.hotel.inventory.inbound.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.hotel.inventory.stock.domain.StockFieldChange;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@TableName("inv_stock_inbound_change_log")
public class InvStockInboundChangeLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long inboundId;
    private String materialName;
    private String operator;
    private String changesJson;
    private LocalDateTime createTime;

    @TableField(exist = false)
    private List<StockFieldChange> changes;
}
