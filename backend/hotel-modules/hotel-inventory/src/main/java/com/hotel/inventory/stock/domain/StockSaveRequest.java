package com.hotel.inventory.stock.domain;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 新增或修改用品。修改时忽略 quantity，数量只能走入库或申领。
 * 编辑前后任一方为贵重品时，修改提交内置两级审批而不是立即生效。
 */
@Data
public class StockSaveRequest {

    private Long mdItemId;
    @NotBlank(message = "用品名称不能为空")
    private String itemName;
    @NotBlank(message = "种类不能为空")
    private String kind;
    private String kindName;
    private String spec;
    private String unit;
    private BigDecimal quantity;
    private BigDecimal safetyQty;
    private Integer preciousFlag;
    private String alertMobile;
    private String remark;
    private Integer status;
    /** 编辑用品时可选填写的修改原因，写入修改日志。 */
    private String changeReason;
}
