package com.hotel.purchase.requisition;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
class KitchenBoard {
    private String role;
    private String department;
    private KitchenAccount currentAccount;
    private List<String> departments = new ArrayList<>();
    private List<String> categories = new ArrayList<>();
    private List<KitchenRequisition> requisitions = new ArrayList<>();
    private java.util.Map<String, Integer> urgentPendingByDate = java.util.Map.of();
    private List<KitchenLoss> losses = new ArrayList<>();
    private List<String> preciousItems = new ArrayList<>();
    private CollectionWindow collection;
    private String updatedAt;
}

@Data
class CollectionWindow {
    private String cutoffTime;
    private String serverNow;
    private String timezone;
    private String updatedBy;
    private String updatedAt;
}

@Data
class KitchenAccount {
    private String id;
    private String username;
    private String name;
    private String role;
    private String department;
}

@Data
class KitchenRequisition {
    private String id;
    private String date;
    private String department;
    private Integer itemNumber;
    private Integer sourceRow;
    private String category;
    private String itemName;
    private BigDecimal quantity;
    private String unit;
    private String note;
    private String person;
    private String accountId;
    private String status;
    private String submittedAt;
    private List<HistoryAction> history = new ArrayList<>();
    private String source;
    private String recvUnit;
    private BigDecimal recvQty;
    private BigDecimal unitPrice;
    private BigDecimal amount;
    private String receivedAt;
    private boolean emergency;
    private String emergencyFlowId;
    private String emergencyFlowStatus;
    private Integer emergencyCurrentStep;
    private Integer emergencyTotalSteps;
    private String emergencyCurrentStepName;
}

@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
class HistoryAction {
    private String action;
    private String actor;
    private String at;
    private String reason;
}

@Data
class KitchenLoss {
    private String recordType;
    private boolean demo;
    private String id;
    private String itemName;
    private String department;
    private String person;
    private String accountId;
    private BigDecimal quantity;
    private String unit;
    private String reason;
    private String createdAt;
}

@Data
class CatalogPage {
    private List<CatalogItem> items = new ArrayList<>();
    private int total;
    private List<String> categories = new ArrayList<>();
}

@Data
class CatalogItem {
    private Integer itemNumber;
    private String category;
    private String itemName;
    private String unit;
    private Integer sourceRow;
}

@Data
class SubmitRequest {
    private String date;
    private List<LineRequest> items;
    private String emergencyReason;
}

@Data
class LineRequest {
    private String category;
    private String itemName;
    private String unit;
    private BigDecimal quantity;
    private String note;
}

@Data
class ApproveRequest {
    private List<String> ids;
}

@Data
class ReturnRequest {
    private String id;
    private String reason;
}

@Data
class ResubmitRequest extends LineRequest {
    private String id;
    private String emergencyReason;
}

@Data
class LossRequest {
    private String recordType;
    private String itemName;
    private BigDecimal quantity;
    private String unit;
    private String reason;
}

@Data
class PreciousRequest {
    private String itemName;
    private Boolean enabled;
}

@Data
class CutoffRequest {
    private String cutoffTime;
}
