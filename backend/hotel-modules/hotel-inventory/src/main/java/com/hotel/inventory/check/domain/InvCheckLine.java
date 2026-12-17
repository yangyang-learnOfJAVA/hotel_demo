package com.hotel.inventory.check.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 贵重品盘点明细 inv_check_line。只有 create_time 和 deleted，不继承 BaseEntity。
 */
@Data
@TableName("inv_check_line")
public class InvCheckLine {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long checkId;
    private Long itemId;
    private String itemName;
    private String unit;
    private BigDecimal bookQty;
    private BigDecimal actualQty;
    private BigDecimal diffQty;
    private String remark;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer deleted;
}
