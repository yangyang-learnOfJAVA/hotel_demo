package com.hotel.inventory.stock.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.hotel.inventory.approval.domain.InventoryApprovalFlow;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 用品资料修改日志。APPLIED 为普通用品的立即修改；
 * PENDING / APPROVED / REJECTED 为贵重用品编辑审批的完整轨迹。
 */
@Data
@TableName("inv_stock_change_log")
public class InvStockChangeLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String changeNo;
    private Long itemId;
    private String itemName;
    private String status;
    private Long applicantId;
    private String applicantName;
    private String reason;
    private String beforeJson;
    private String afterJson;
    private String flowId;
    private LocalDateTime appliedAt;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    @TableField(exist = false)
    private List<StockFieldChange> changes;
    @TableField(exist = false)
    private InventoryApprovalFlow flow;
}
