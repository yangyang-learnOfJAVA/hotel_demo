package com.hotel.inventory.alert.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 低库存短信日志 inv_alert_log。表只有 create_time，没有 deleted 和更新字段。
 */
@Data
@TableName("inv_alert_log")
public class InvAlertLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long itemId;
    private String itemName;
    private BigDecimal quantity;
    private BigDecimal safetyQty;
    private String mobile;
    private String content;
    /** SUCCESS / FAIL */
    private String sendStatus;
    private String errorMsg;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
