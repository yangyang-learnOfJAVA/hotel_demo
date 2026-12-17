package com.hotel.inventory.apply.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.hotel.common.core.domain.BaseEntity;
import com.hotel.inventory.approval.domain.InventoryApprovalFlow;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

/**
 * 申领单头 inv_apply。新申领由 InventoryApprovalService 驱动两级模拟飞书审批，
 * 终审通过后才扣库存；流程节点与抄送另外存储。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_apply")
public class InvApply extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String applyNo;
    private Long applicantId;
    private String applicantName;
    private String purpose;
    /** DONE 已扣库存 */
    private String status;
    private String approvalStatus;
    private String approvedBy;
    private java.time.LocalDateTime approvedAt;
    private String reviewRemark;
    private String remark;

    /** 明细，查询时组装，不是表字段。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @TableField(exist = false)
    private List<InvApplyLine> lines;

    /** 当前审批流程；历史已完成且没有流程的记录为空。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @TableField(exist = false)
    private InventoryApprovalFlow flow;
}
