package com.hotel.inventory.approval.domain;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 库存域审批流视图。流程节点沿用系统现有的本地模拟飞书配置：
 * 管理员初审 → 采购复核 → 抄送仓管。
 */
@Data
public class InventoryApprovalFlow {

    private String id;
    private String businessType;
    private Long businessId;
    private String bizNo;
    private String title;
    private Long applicantId;
    private String applicantName;
    private String reason;
    private String status;
    private Integer currentStep;
    private Integer totalSteps;
    private String currentStepName;
    private LocalDateTime createdAt;
    private LocalDateTime finishedAt;
    private boolean actionable;
    private List<String> details = new ArrayList<>();
    private List<InventoryApprovalStep> steps = new ArrayList<>();
    private List<InventoryApprovalCc> ccs = new ArrayList<>();

    public String getBusinessTypeName() {
        if ("APPLY".equals(businessType)) {
            return "用品申领";
        }
        if ("STOCK_EDIT".equals(businessType)) {
            return "库存修改";
        }
        return businessType == null ? "" : businessType;
    }
}
