package com.hotel.inventory.approval.domain;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class InventoryApprovalCc {

    private Long id;
    private String flowId;
    private Long recipientId;
    private String recipientName;
    private LocalDateTime createdAt;
    private LocalDateTime readAt;
}
