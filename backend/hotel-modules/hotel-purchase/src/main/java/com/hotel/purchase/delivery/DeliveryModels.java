package com.hotel.purchase.delivery;

import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
class DeliveryBoard {
    private List<DeliveryView> deliveries = new ArrayList<>();
    private List<UnitFactor> unitConversions = new ArrayList<>();
    private List<String> suppliers = new ArrayList<>();
    private Long selectedId;
    private String recognitionMode;
    private String serverNow;
}

@Data
class DeliveryView {
    private Long id;
    private String deliveryNo;
    private String deliveryDate;
    private String supplierName;
    private String customerName;
    private BigDecimal totalAmount;
    private String attachUrl;
    private String rawText;
    private String recognitionNote;
    private BigDecimal confidence;
    private String status;
    private String remark;
    private String createBy;
    private String createTime;
    private String confirmedBy;
    private String confirmedAt;
    private List<DeliveryLineView> lines = new ArrayList<>();
}

@Data
class DeliveryLineView {
    private Long id;
    private Integer lineNo;
    private String productName;
    private String unit;
    private BigDecimal qty;
    private BigDecimal unitPrice;
    private BigDecimal amount;
    private String remark;
    private String matchType;
    private List<DeliveryLineMatch> matches = new ArrayList<>();
}

@Data
class DeliveryLineMatch {
    private Long id;
    private String entryId;
    private BigDecimal receivedQty;
    private String receivedUnit;
    private BigDecimal amount;
    private DeliveryMatchInfo entry;
}

@Data
class DeliveryMatchInfo {
    private String id;
    private String date;
    private String department;
    private String category;
    private String itemName;
    private BigDecimal quantity;
    private String unit;
    private BigDecimal receivedQty;
    private BigDecimal remainingQty;
    private String person;
    private String note;
}

@Data
class DeliverySaveRequest {
    private String deliveryNo;
    private String deliveryDate;
    private String supplierName;
    private String customerName;
    private String remark;
    private List<DeliveryLineRequest> lines = new ArrayList<>();
}

@Data
class DeliveryLineRequest {
    private Integer lineNo;
    private String productName;
    private String unit;
    private BigDecimal qty;
    private BigDecimal unitPrice;
    private BigDecimal amount;
    private String remark;
    private String matchType;
    private List<DeliveryLineMatchRequest> matches = new ArrayList<>();
}

@Data
class DeliveryLineMatchRequest {
    private String entryId;
    private BigDecimal receivedQty;
    private String receivedUnit;
    private BigDecimal amount;
}

@Data
class UnitFactor {
    private String fromUnit;
    private String toUnit;
    private BigDecimal factor;
}
