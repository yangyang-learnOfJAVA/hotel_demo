package com.hotel.inventory.apply.domain;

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
 * 申领明细 inv_apply_line。表只有 create_time 与 deleted。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_apply_line")
public class InvApplyLine extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long applyId;
    private Long itemId;
    private String itemName;
    private String unit;
    private BigDecimal applyQty;

    @JsonIgnore
    @TableField(exist = false)
    private LocalDateTime updateTime;
    @JsonIgnore
    @TableField(exist = false)
    private String updateBy;
    @JsonIgnore
    @TableField(exist = false)
    private String createBy;
}
