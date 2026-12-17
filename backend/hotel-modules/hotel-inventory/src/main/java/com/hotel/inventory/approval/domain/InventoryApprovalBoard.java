package com.hotel.inventory.approval.domain;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
public class InventoryApprovalBoard {

    private String role;
    private Long accountId;
    private String accountName;
    private String accountRoleName;
    private LocalDateTime serverNow;
    private List<InventoryApprovalFlow> flows = new ArrayList<>();
}
