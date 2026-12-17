package com.hotel.inventory.check.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.hotel.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;
import java.util.List;

/**
 * 贵重品盘点单 inv_check。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_check")
public class InvCheck extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String checkNo;
    private LocalDate checkDate;
    /** DONE 已录入 */
    private String status;
    private String remark;

    /** 明细，查询时组装，不是表字段。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @TableField(exist = false)
    private List<InvCheckLine> lines;
}
