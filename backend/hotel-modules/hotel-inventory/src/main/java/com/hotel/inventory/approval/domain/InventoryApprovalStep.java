package com.hotel.inventory.approval.domain;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class InventoryApprovalStep {

    private Long id;
    private Integer stepNo;
    private String nodeName;
    private String approverRole;
    private String approverRoleName;
    private String status;
    private Long approverId;
    private String approverName;
    private String comment;
    private LocalDateTime actedAt;
    private boolean actionable;
}
