package com.hotel.purchase.requisition;

import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
class EmergencyBoard {
    private String role;
    private KitchenAccount currentAccount;
    private List<EmergencyFlow> flows = new ArrayList<>();
    private String serverNow;
}

@Data
class EmergencyFlow {
    private String id;
    private String date;
    private String department;
    private String applicantName;
    private String applicantAccountId;
    private String reason;
    private String status;
    private Integer currentStep;
    private Integer totalSteps;
    private String currentStepName;
    private String createdAt;
    private String finishedAt;
    private boolean actionable;
    private List<EmergencyStep> steps = new ArrayList<>();
    private List<EmergencyCc> ccs = new ArrayList<>();
    private List<EmergencyItem> items = new ArrayList<>();
}

@Data
class EmergencyStep {
    private Long id;
    private Integer stepNo;
    private String nodeName;
    private String approverRole;
    private String approverRoleName;
    private String status;
    private String approverName;
    private String comment;
    private String actedAt;
    private boolean actionable;
}

@Data
class EmergencyCc {
    private Long id;
    private String flowId;
    private Long recipientId;
    private String recipientName;
    private String recipientRole;
    private String createdAt;
    private String readAt;
}

@Data
class EmergencyItem {
    private String id;
    private String category;
    private String itemName;
    private BigDecimal quantity;
    private String unit;
    private String note;
}

@Data
class EmergencyActionRequest {
    private String flowId;
    private String comment;
}
