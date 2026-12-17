package com.hotel.inventory.stock.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.hotel.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 用品库存台账 inv_item。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_item")
public class InvItem extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long mdItemId;
    private String itemName;
    /** KITCHEN / OFFICE / CUSTOM */
    private String kind;
    private String kindName;
    private String spec;
    private String unit;
    private BigDecimal quantity;
    private BigDecimal safetyQty;
    /** 1 贵重品 */
    private Integer preciousFlag;
    private String alertMobile;
    /** 上次低库存短信时间，补齐到安全库存后清空 */
    private LocalDateTime lastAlertTime;
    /** 1 启用 0 停用 */
    private Integer status;
    private String remark;

    /** 是否有待审批的贵重用品修改。仅用于接口返回，不是表字段。 */
    @TableField(exist = false)
    private Boolean pendingApproval;
    @TableField(exist = false)
    private String pendingFlowId;
    @TableField(exist = false)
    private String pendingChangeNo;
}
